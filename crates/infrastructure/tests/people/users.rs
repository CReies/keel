//! Several users in the same Keel: nobody sees or changes what belongs to another. All data is made up.

#![allow(clippy::unwrap_used, clippy::inconsistent_digit_grouping)]

use crate::common;

use axum::body::Body;
use axum::http::{Method, StatusCode};
use common::*;
use http_body_util::BodyExt;
use keel_infrastructure::{AppState, Hub, backups, db::Db, prices, session};
use rusqlite::Connection;
use serde_json::{Value, json};
use std::collections::BTreeSet;
use std::path::Path;
use std::sync::atomic::Ordering;
use std::time::Duration;
use tower::ServiceExt;
use uuid::Uuid;

/// In everything the administrator writes. The others write the same with another word.
const SECRET: &str = "Secret";

fn id() -> String {
    Uuid::now_v7().to_string()
}

/// Sends it as someone, and answers the text of the body, also of a file.
async fn send(p: &TestApp, cookie: &str, r: &Step) -> (StatusCode, String) {
    let request = if r.route.contains("/imports/actual") || r.route.ends_with("/messages") {
        form(&r.path, cookie, b"not a zip", &json!({}))
    } else if r.route.starts_with("/companions") && r.method == "POST" {
        let mut request = http_request("POST", &r.path, cookie, &Value::Null);
        *request.body_mut() = Body::from(plum::demo(r.body.clone()));
        request
    } else if r.route == "/transactions/{id}/files" && r.method == "POST" {
        let (id, name) = (text(&r.body["id"]), text(&r.body["name"]));
        attachment(&r.path, cookie, &id, &name, name.as_bytes())
    } else {
        http_request(&r.method, &r.path, cookie, &r.body)
    };
    let answer = p.app.clone().oneshot(request).await.unwrap();
    let status = answer.status();
    let bytes = answer.into_body().collect().await.unwrap().to_bytes();
    (status, String::from_utf8_lossy(&bytes).into_owned())
}

/// One request to one of the routes, written as in `web.rs` and `http/routes.rs`.
#[derive(Clone)]
struct Step {
    method: String,
    route: String,
    path: String,
    body: Value,
}

/// The routes that both declare, so that a new one cannot be forgotten here.
fn declared() -> BTreeSet<(String, String)> {
    let mut all = BTreeSet::new();
    let source = include_str!("../../src/web.rs");
    let own = &source[..source.find("let web = &state.config.web").unwrap()];
    let shared = include_str!("../../src/http/routes.rs");
    for part in [own, shared].into_iter().flat_map(|s| s.split(".route(").skip(1)) {
        let path = part.split('"').nth(1).unwrap();
        for method in [Method::GET, Method::POST, Method::PUT, Method::DELETE] {
            let call = format!("{}(", method.as_str().to_lowercase());
            let mut found = part.match_indices(&call).map(|(i, _)| part[..i].chars().last());
            if found.any(|c| c.is_some_and(|c| c == '.' || c.is_whitespace())) {
                all.insert((method.to_string(), path.to_owned()));
            }
        }
    }
    assert!(all.len() > 100, "{}", all.len());
    all
}

/// Two users that do exactly the same with the same identifiers, one step behind the other, and a
/// third one that arrives when everything is full and tries it all.
struct Walk {
    p: TestApp,
    guest: String,
    guest_state: AppState,
    done: Vec<Step>,
    /// What did not work for the administrator: a request that fails proves nothing.
    unexpected: Vec<String>,
}

impl Walk {
    fn check(who: &str, r: &Step, status: StatusCode, text: &str, alien: &str) {
        let what = format!("{who}: {} {}", r.method, r.path);
        assert!(!text.contains(alien), "{what} shows what is not theirs: {text}");
        assert_ne!(status, StatusCode::INTERNAL_SERVER_ERROR, "{what}: {text}");
    }

    /// First the guest, which must not touch anything of the administrator, and then the
    /// administrator, for whom it has to work as expected.
    async fn step(
        &mut self,
        method: &str,
        route: &str,
        args: &[&str],
        body: Value,
        code: u16,
    ) -> Value {
        let mut path = format!("/api{route}");
        for a in args {
            let (i, j) = (path.find('{').unwrap(), path.find('}').unwrap());
            path.replace_range(i..=j, a);
        }
        let route = route.split('?').next().unwrap().to_owned();
        let r = Step { method: method.into(), route, path, body };
        let mine = serde_json::from_str(&r.body.to_string().replace(SECRET, "Mine")).unwrap();
        let twin = Step { body: mine, path: r.path.replace(SECRET, "Mine"), ..r.clone() };

        let before = state_of(&self.p.db).await;
        let (status, text) = send(&self.p, &self.guest, &twin).await;
        Self::check("guest", &r, status, &text, SECRET);
        assert_eq!(before, state_of(&self.p.db).await, "the guest changed: {method} {}", r.path);

        let before = state_of(&self.guest_state.db).await;
        let cookie = self.p.cookie.clone();
        let (status, text) = send(&self.p, &cookie, &r).await;
        Self::check("administrator", &r, status, &text, "Mine");
        if status.as_u16() != code {
            self.unexpected.push(format!("{method} {}: {status} {text}", r.path));
        }
        assert_eq!(before, state_of(&self.guest_state.db).await, "{method} {}", r.path);
        self.done.push(twin);
        serde_json::from_str(&text).unwrap_or(Value::Null)
    }

    async fn ok(&mut self, method: &str, route: &str, args: &[&str], body: Value) -> Value {
        self.step(method, route, args, body, 200).await
    }

    async fn get(&mut self, route: &str, args: &[&str]) -> Value {
        self.ok("GET", route, args, Value::Null).await
    }

    async fn delete(&mut self, route: &str, args: &[&str]) -> Value {
        self.ok("DELETE", route, args, Value::Null).await
    }
}

async fn walk() -> Walk {
    let p = TestApp::logged_in().await;
    let (guest, user) = p.guest("Guest").await;
    let guest_state = p.hub.person(&user).await.unwrap();
    Walk { p, guest, guest_state, done: vec![], unexpected: vec![] }
}

fn named(kind: &str, account: &str, amount: i64, date: &str) -> Value {
    with(tx(kind, account, amount, date), json!({ "description": format!("{SECRET} thing") }))
}

fn text(v: &Value) -> String {
    v.as_str().unwrap().to_owned()
}

fn cdt_terms(maturity: &str) -> Value {
    json!({ "principal": 1_000_000_00, "annual": "10", "opened": "2027-01-10", "maturity": maturity,
        "day_count": "360", "payout": "monthly", "withholding": "4" })
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
#[allow(clippy::too_many_lines)]
async fn no_route_reaches_what_belongs_to_another() {
    let mut w = walk().await;
    let none = Value::Null;

    // Accounts, transactions and closings.
    let (bank, wallet, card, usd) = (id(), id(), id(), id());
    for (account, name, kind, currency, balance) in [
        (&bank, "bank", "bank", "COP", 90_000_000_00_i64),
        (&wallet, "wallet", "wallet", "COP", 0),
        (&card, "card", "card", "COP", 0),
        (&usd, "dollars", "bank", "USD", 100_00),
    ] {
        let a = json!({ "id": account, "name": format!("{SECRET} {name}"), "kind": kind, "currency": currency,
            "charges_gmf": false, "opening_balance": balance, "opening_date": "2027-01-01" });
        w.ok("POST", "/accounts", &[], a).await;
    }
    w.get("/accounts", &[]).await;
    let edit = json!({ "version": 1, "name": format!("{SECRET} purse"), "kind": "wallet",
        "charges_gmf": false, "archived": false });
    w.ok("PUT", "/accounts/{id}", &[&wallet], edit).await;
    let lunch = named("expense", &bank, 25_000_00, "2027-03-02");
    let lunch_id = text(&lunch["id"]);
    w.ok("POST", "/transactions", &[], lunch.clone()).await;
    let edited = with(lunch.clone(), json!({ "version": 1, "amount": 26_000_00, "note": SECRET }));
    w.ok("PUT", "/transactions/{id}", &[&lunch_id], edited).await;
    w.get("/transactions/{id}", &[&lunch_id]).await;
    let receipt = id();
    let body = json!({ "id": receipt, "name": format!("{SECRET}.txt") });
    w.ok("POST", "/transactions/{id}/files", &[&lunch_id], body.clone()).await;
    w.get("/files/{id}", &[&receipt]).await;
    w.delete("/transactions/{id}/files/{file}", &[&lunch_id, &receipt]).await;
    w.ok("POST", "/transactions/{id}/files", &[&lunch_id], body).await;
    let batch = json!({ "transactions": [{ "id": lunch_id, "version": 2 }],
        "change": { "action": "tag", "tag": SECRET } });
    w.ok("POST", "/transactions/batch", &[], batch).await;
    let v = w.ok("DELETE", "/transactions/{id}?version=3", &[&lunch_id], none.clone()).await;
    assert_ne!(v["code"], "transaction_changed");
    w.ok("POST", "/transactions/restore", &[], json!({ "ids": [lunch_id] })).await;
    let list = w.get("/transactions?limit=50", &[]).await;
    assert!(list.to_string().contains(SECRET), "the test would not notice a leak");
    w.get("/transactions/export", &[]).await;
    w.get("/suggestions", &[]).await;
    w.get("/accounts/{id}/reconciliation?date=2027-03-01", &[&bank]).await;
    let closing = json!({ "date": "2027-01-31", "balance": 90_000_000_00_i64 });
    w.ok("POST", "/accounts/{id}/closings", &[&bank], closing).await;
    w.delete("/accounts/{id}/closings/{date}", &[&bank, "2027-01-31"]).await;

    // Categories, budgets and what the banks say.
    let c = json!({ "name": format!("{SECRET} hobby"), "kind": "expense", "parent_id": null });
    let hobby = text(&w.ok("POST", "/categories", &[], c).await["id"]);
    let c = json!({ "name": format!("{SECRET} pastime"), "archived": false });
    w.ok("PUT", "/categories/{id}", &[&hobby], c).await;
    w.get("/categories", &[]).await;
    let budget = json!({ "category_id": "mercado", "currency": "COP", "from": "2027-03-01", "amount": 77_000_00 });
    w.ok("PUT", "/budgets", &[], budget).await;
    w.get("/budgets", &[]).await;
    let concepts = json!({ "concepts": [{ "place": format!("{SECRET} store"), "kind": "expense",
        "description": SECRET, "category_id": "mercado", "automatic": true }], "forgotten": [],
        "products": [{ "name": format!("{SECRET} product"), "account_id": bank }] });
    w.ok("PUT", "/concepts", &[], concepts).await;
    w.get("/concepts", &[]).await;
    let mine = json!({ "theme": "keel", "name": SECRET, "accent": "#ff2bd6" });
    let look = json!({ "changes": [{ "key": "mine", "value": mine, "ago": 0 }] });
    w.ok("PUT", "/look", &[], look).await;
    w.get("/look", &[]).await;
    let companion = json!({ "name": format!("{SECRET} dragon") });
    w.ok("POST", "/companions/preview", &[], companion.clone()).await;
    w.ok("POST", "/companions", &[], companion.clone()).await;
    w.delete("/companions/{id}", &["own-plum"]).await;
    w.ok("POST", "/companions", &[], companion).await;
    let v = w.get("/companions", &[]).await;
    assert!(v.to_string().contains(SECRET), "the test would not notice a leak");

    // Cards.
    let settings = json!({ "version": 0, "credit_limit": 5_000_000_00_i64, "last4": "1234",
        "terms": { "cutoff_day": 10, "includes_cutoff_day": true,
            "payment": { "rule": "day_of_month", "value": 5 }, "monthly_fee": 0,
            "interest_method": "monthly", "defers_first_interest": false,
            "charges_payment_day": false, "excess": "last_installments",
            "truncates_installments": false, "alternative_percent": null },
        "rates": { "purchase": [{ "from": "2027-01-01", "annual": "25" }], "advance": [], "late": [] } });
    w.ok("PUT", "/cards/{id}", &[&card], settings).await;
    let purchase = with(
        named("expense", &card, 600_000_00, "2027-02-03"),
        json!({ "card": { "nature": "purchase", "installments": 3, "with_interest": true,
            "annual_rate": null, "target_id": null } }),
    );
    w.ok("POST", "/transactions", &[], purchase).await;
    w.get("/cards", &[]).await;
    w.get("/cards/{id}", &[&card]).await;
    w.get("/cards/{id}/simulation?amount=100000&date=2027-03-20", &[&card]).await;
    w.ok("POST", "/cards/{id}/statements/{cutoff}/costs", &[&card, "2027-02-10"], none.clone())
        .await;
    let statement = json!({ "due": "2027-04-08", "minimum": 200_000_00, "total": 600_000_00,
        "interest": 0, "late_interest": 0 });
    w.ok("PUT", "/cards/{id}/statements/{cutoff}", &[&card, "2027-03-12"], statement).await;
    w.delete("/cards/{id}/statements/{cutoff}", &[&card, "2027-03-12"]).await;

    // Scheduled ones.
    let schedule = id();
    let data = json!({ "name": format!("{SECRET} rent"), "kind": "expense", "account_id": bank,
        "to_account_id": null, "category_id": null, "charges_gmf": false, "subscription": true,
        "automatic": false, "recurrence": { "start": "2027-03-15", "unit": "month", "every": 1,
            "month_end": false, "until": null } });
    let new = with(data.clone(), json!({ "id": schedule, "amount": 38_900_00 }));
    w.ok("POST", "/schedules", &[], new).await;
    w.get("/schedules", &[]).await;
    let version = |v: &Value| v["schedule"]["version"].clone();
    let v = w.get("/schedules/{id}", &[&schedule]).await;
    let v = w
        .ok("PUT", "/schedules/{id}", &[&schedule], with(data, json!({ "version": version(&v) })))
        .await;
    let price = json!({ "version": version(&v), "from": "2027-04-01", "amount": 40_000_00 });
    let v = w.ok("PUT", "/schedules/{id}/price", &[&schedule], price).await;
    let paused = json!({ "version": version(&v), "status": "paused" });
    let v = w.ok("PUT", "/schedules/{id}/status", &[&schedule], paused).await;
    let active = json!({ "version": version(&v), "status": "active" });
    w.ok("PUT", "/schedules/{id}/status", &[&schedule], active).await;
    let paid = json!({ "action": "record", "date": "2027-03-15", "amount": 38_900_00, "update_price": false });
    w.ok("PUT", "/schedules/{id}/occurrences/{date}", &[&schedule, "2027-03-15"], paid).await;
    w.get("/calendar?from=2027-02-01&to=2027-04-30", &[]).await;
    let v = w.delete("/schedules/{id}/occurrences/{date}", &[&schedule, "2027-03-15"]).await;
    let path = format!("/schedules/{{id}}?version={}", version(&v));
    w.delete(&path, &[&schedule]).await;

    // Investments.
    let (cdt, place) = (id(), id());
    let new = json!({ "id": cdt, "place": { "account_id": place, "name": format!("{SECRET} place") },
        "name": format!("{SECRET} deposit"), "terms": cdt_terms("2027-03-10"), "funding": null });
    w.ok("POST", "/cdts", &[], new).await;
    let edit =
        json!({ "version": 1, "name": format!("{SECRET} CDT"), "terms": cdt_terms("2027-03-10") });
    w.ok("PUT", "/cdts/{id}", &[&cdt], edit).await;
    let receipt = |date: &str, amount: i64| json!({ "date": date, "amount": amount, "transaction_id": id(), "to_account_id": null });
    w.ok(
        "PUT",
        "/cdts/{id}/payments/{date}",
        &[&cdt, "2027-02-10"],
        receipt("2027-02-10", 7_000_00),
    )
    .await;
    w.delete("/cdts/{id}/payments/{date}", &[&cdt, "2027-02-10"]).await;
    for date in ["2027-02-10"] {
        w.ok("PUT", "/cdts/{id}/payments/{date}", &[&cdt, date], receipt(date, 7_000_00)).await;
    }
    w.ok("PUT", "/cdts/{id}/closing", &[&cdt], receipt("2027-03-10", 1_000_000_00)).await;
    w.delete("/cdts/{id}/closing", &[&cdt]).await;
    let mut again = cdt_terms("2027-09-11");
    again["opened"] = json!("2027-03-11");
    let next = id();
    let renewal = json!({ "id": next, "date": "2027-03-11", "amount": 1_000_000_00,
        "name": format!("{SECRET} renewed"), "terms": again });
    w.ok("POST", "/cdts/{id}/renewal", &[&cdt], renewal).await;
    w.get("/investments", &[]).await;
    w.delete("/cdts/{id}?version=1", &[&next]).await;
    let asset = id();
    let fields = json!({ "name": format!("{SECRET} stock"), "kind": "stock", "fund_code": null });
    let new =
        with(fields.clone(), json!({ "id": asset, "place": { "account_id": place, "name": "x" } }));
    w.ok("POST", "/assets", &[], new).await;
    w.ok("PUT", "/assets/{id}", &[&asset], with(fields, json!({ "version": 1 }))).await;
    let v = w.get("/assets/{id}", &[&asset]).await;
    let buy = id();
    let operation = json!({ "id": buy, "version": 0, "date": "2027-03-11", "kind": "buy", "units": "10",
        "amount": 50_000_00, "fee": 0, "fx": null });
    w.ok("PUT", "/assets/{id}/operations", &[&asset], operation).await;
    w.ok("PUT", "/assets/{id}/prices", &[&asset], json!({ "date": "2027-03-12", "price": "5100" }))
        .await;
    w.delete("/assets/{id}/prices/{date}", &[&asset, "2027-03-12"]).await;
    w.delete("/assets/{id}/operations/{operation}?version=1", &[&asset, &buy]).await;
    let path = format!("/assets/{{id}}?version={}", v["asset"]["version"]);
    w.delete(&path, &[&asset]).await;
    w.ok(
        "PUT",
        "/rates",
        &[],
        json!({ "currency": "USD", "date": "2027-03-14", "rate": "3999.5" }),
    )
    .await;
    w.get("/rates", &[]).await;
    w.ok("POST", "/prices/refresh", &[], none.clone()).await;
    w.step("GET", "/funds?text=made", &[], none.clone(), 422).await;

    let region = json!({ "country": "CO", "currency": "COP", "zone": "America/Bogota", "numbers": "comma",
        "tax": { "name": format!("{SECRET} tax"), "percent": "0.4" } });
    w.ok("PUT", "/region", &[], region).await;
    w.get("/region", &[]).await;
    w.ok("PUT", "/language", &[], json!({ "language": "en" })).await;
    w.get("/language", &[]).await;
    w.ok("PUT", "/language", &[], json!({ "language": "es" })).await;
    w.get("/region/options", &[]).await;

    // Goals and loans.
    let goal = id();
    let fields = json!({ "name": format!("{SECRET} trip"), "kind": "saving", "target": 900_000_00,
        "months": null, "deadline": null });
    w.ok("POST", "/goals", &[], with(fields.clone(), json!({ "id": goal, "currency": "COP" })))
        .await;
    w.ok("PUT", "/goals/{id}", &[&goal], with(fields, json!({ "version": 1 }))).await;
    let shares = json!({ "version": 2, "shares": [{ "account_id": bank, "share": { "by": "amount", "amount": 100_00 } }] });
    w.ok("PUT", "/goals/{id}/shares", &[&goal], shares).await;
    w.get("/goals", &[]).await;
    w.ok("PUT", "/goals/{id}/closing", &[&goal], json!({ "date": "2027-03-14", "purchase": null }))
        .await;
    let v = w.delete("/goals/{id}/closing", &[&goal]).await;
    w.delete(&format!("/goals/{{id}}?version={}", v["version"]), &[&goal]).await;
    let (loan, lent) = (id(), id());
    let new = json!({ "id": loan, "name": format!("{SECRET} friend"), "direction": "lent", "currency": "COP",
        "amount": 500_000_00, "date": "2027-02-01", "annual": "12", "due": null,
        "money": { "source": "new", "transaction_id": lent, "account_id": bank, "charges_gmf": false, "repeated": true } });
    w.ok("POST", "/loans", &[], new).await;
    let v = w.get("/loans", &[]).await;
    let edit = json!({ "version": v[0]["version"], "name": format!("{SECRET} buddy"), "annual": "12",
        "due": null, "archived": false });
    w.ok("PUT", "/loans/{id}", &[&loan], edit).await;
    let part = id();
    let payment = json!({ "money": { "source": "new", "transaction_id": part, "account_id": bank,
        "charges_gmf": false, "repeated": true }, "amount": 100_000_00, "date": "2027-03-01",
        "interest": 0, "interest_id": id() });
    w.ok("POST", "/loans/{id}/payments", &[&loan], payment).await;
    let interest = json!({ "interest": 1_000_00, "interest_id": id() });
    w.ok("PUT", "/loans/{id}/payments/{transaction}/interest", &[&loan, &part], interest).await;
    w.delete("/loans/{id}/payments/{transaction}", &[&loan, &part]).await;
    let empty = id();
    let new = json!({ "id": empty, "name": format!("{SECRET} debt"), "direction": "borrowed", "currency": "COP",
        "amount": 1_000_00, "date": "2027-02-01", "annual": null, "due": null, "money": null });
    w.ok("POST", "/loans", &[], new).await;
    let v = w.get("/loans", &[]).await;
    let v = v.as_array().unwrap().iter().find(|l| l["id"] == empty.as_str()).unwrap().clone();
    w.delete(&format!("/loans/{{id}}?version={}", v["version"]), &[&empty]).await;
    w.get("/summary", &[]).await;
    w.get("/trends", &[]).await;

    // Imports and backups.
    let csv =
        format!("Fecha;Detalle;Valor\n03/02/2027;{SECRET};45.000,50\n25/02/2027;Other;1.000,00\n");
    let v = w.ok("POST", "/imports/csv", &[], json!({ "text": csv, "options": null })).await;
    let template = json!({ "headers": v["headers"], "options": v["options"] });
    w.ok("PUT", "/csv-templates/{name}", &[SECRET], template).await;
    let lines = json!([{ "file": "a.pdf", "lines": ["Receipt"] }]);
    w.ok("POST", "/imports/statements", &[], lines).await;
    let reading = json!({ "file": format!("{SECRET}.csv"), "readings": [{ "account_id": wallet, "product": null,
        "rows": [{ "date": "2027-02-15", "amount": -5_000, "description": format!("{SECRET} shop") }], "cutoffs": [] }] });
    w.ok("POST", "/imports/reading/preview", &[], reading.clone()).await;
    w.ok("POST", "/imports/reading", &[], reading).await;
    let v = w.get("/imports", &[]).await;
    w.ok("POST", "/imports/{id}/undo", &[&text(&v[0]["id"])], none.clone()).await;
    let routes = ["/actual/preview", "/actual", "/investments/preview", "/investments"];
    for route in routes.map(|r| format!("/imports{r}")) {
        w.step("POST", &route, &[], none.clone(), 422).await;
    }
    w.step("POST", "/imports/categories/preview", &[], json!({ "text": SECRET }), 422).await;
    let chosen = json!([{ "name": format!("{SECRET} play"), "kind": "expense", "children": [] }]);
    w.ok("POST", "/imports/categories", &[], chosen).await;
    let v = w.ok("POST", "/backups", &[], none.clone()).await;
    assert_eq!(v[0]["name"], "keel-2027-03-15.db");
    let v = w.get("/backups", &[]).await;
    // The file has the same name for everyone, and also each of those made before importing.
    for b in v.as_array().unwrap() {
        w.get("/backups/{name}", &[&text(&b["name"])]).await;
    }

    // The assistant. Its answers are tried with a simulated one in the other tests.
    let settings = json!({ "provider": "openai", "url": "https://api.openai.com/v1", "model": format!("{SECRET}-model"),
        "key": format!("{SECRET}-key"), "reads_images": true,
        "price": { "input": 1, "cached": 1, "output": 1 }, "voice": null,
        "monthly_limit": 5_000_000, "keep_days": null, "accepted": true });
    w.ok("PUT", "/assistant", &[], settings).await;
    w.get("/assistant", &[]).await;
    w.ok("POST", "/assistant/unlock", &[], none.clone()).await;
    let (chat, message) = (id(), id());
    let proposals: Vec<(String, Value)> = (0..2)
        .map(|_| named("expense", &bank, 9_000_00, "2027-03-14"))
        .map(|d| (text(&d["id"]), d))
        .collect();
    let (chat2, rows) = (chat.clone(), proposals.clone());
    // Only the administrator has them: nobody else can answer them.
    w.p.db
        .write(move |c| {
            c.execute("INSERT INTO conversations VALUES (?1, ?2, ?3, ?3)", rusqlite::params![chat2, SECRET, NOW])?;
            c.execute(
                "INSERT INTO messages (id, conversation_id, role, text, status, created_at) VALUES (?1, ?2, 'assistant', ?3, 'done', ?4)",
                rusqlite::params![message, chat2, SECRET, NOW],
            )?;
            for (n, (id, d)) in rows.iter().enumerate() {
                c.execute(
                    "INSERT INTO proposals (id, message_id, number, data, status, expires_at) VALUES (?1, ?2, ?3, ?4, 'open', ?5)",
                    rusqlite::params![id, message, i64::try_from(n).unwrap() + 1, d.to_string(), NOW + 9_999],
                )?;
            }
            Ok(())
        })
        .await
        .unwrap();
    w.get("/conversations", &[]).await;
    w.get("/conversations/{id}", &[&chat]).await;
    w.step("POST", "/conversations/{id}/messages", &[&chat], none.clone(), 422).await;
    let (first, second) = (&proposals[0].0, &proposals[1].0);
    w.ok("POST", "/proposals/{id}/confirm", &[first], none.clone()).await;
    w.ok("POST", "/proposals/{id}/undo", &[first], none.clone()).await;
    w.ok("POST", "/proposals/{id}/cancel", &[second], none.clone()).await;
    w.delete("/conversations/{id}", &[&chat]).await;

    // What belongs to the installation: of the others, only their own part.
    for bot in ["/discord", "/telegram"] {
        w.get(bot, &[]).await;
        w.step("PUT", bot, &[], json!({ "token": "made-up" }), 422).await;
        w.step("POST", &format!("{bot}/code"), &[], none.clone(), 422).await;
        w.delete(&format!("{bot}/link"), &[]).await;
        w.delete(bot, &[]).await;
    }
    w.get("/assistant/services", &[]).await;
    w.ok("PUT", "/assistant/services", &[], json!({ "urls": [] })).await;
    w.get("/plugins", &[]).await;
    w.step("GET", "/plugins/official", &[], none.clone(), 409).await;
    w.step("POST", "/plugins/official/{id}", &["demo"], none.clone(), 409).await;
    w.step("POST", "/plugins/file", &[], none.clone(), 422).await;
    w.step("POST", "/plugins/file/preview", &[], none.clone(), 422).await;
    w.step("DELETE", "/plugins/installed/{id}", &["demo"], none.clone(), 404).await;
    w.step("PUT", "/plugins/installed/{id}/key", &["demo"], json!({ "key": "made-up" }), 404).await;
    w.step("GET", "/prices/quote?plugin=demo&code=A&currency=USD", &[], none.clone(), 404).await;
    w.get("/users", &[]).await;
    let other = w.ok("POST", "/users", &[], json!({ "name": "Third" })).await;
    let third = text(&other["user"]["id"]);
    w.ok("POST", "/users/{id}/code", &[&third], none.clone()).await;
    w.ok("PUT", "/users/{id}", &[&third], json!({ "active": false })).await;
    w.ok("PUT", "/me", &[], json!({ "name": format!("{SECRET} name") })).await;
    w.get("/devices", &[]).await;
    let v = w.get("/sessions", &[]).await;
    assert_eq!(v.as_array().unwrap().len(), 1);
    w.delete("/devices/{id}", &[&text(&v[0]["id"])]).await;
    w.delete("/sessions/{id}", &["0000000000000000"]).await;
    let passwords = json!({ "current": PASSWORD, "password": "another made-up password" });
    w.ok("PUT", "/me/password", &[], passwords).await;
    w.get("/session", &[]).await;
    w.get("/health", &[]).await;
    // At the end: it leaves the others with nothing to read.
    w.ok("POST", "/start-over", &[], none.clone()).await;
    w.step("POST", "/setup", &[], json!({ "code": "made-up", "password": PASSWORD }), 422).await;

    assert!(w.unexpected.is_empty(), "{:#?}", w.unexpected);

    // Whoever arrives with everything full and tries it all, backwards, does not find anything.
    let (late, _) = w.p.guest("Late").await;
    let (a, b) = (state_of(&w.p.db).await, state_of(&w.guest_state.db).await);
    let admin_only = ["/users", "/users/{id}", "/users/{id}/code", "/assistant/services"];
    let mut steps = w.done.clone();
    steps.reverse();
    for r in steps.iter().filter(|r| r.route != "/setup") {
        let (status, text) = send(&w.p, &late, r).await;
        Walk::check("late", r, status, &text, SECRET);
        let is_plugin = r.route.starts_with("/plugins/");
        if is_plugin
            || admin_only.contains(&r.route.as_str())
            || (["/discord", "/telegram"].contains(&r.route.as_str()) && r.method != "GET")
        {
            assert_eq!(status, StatusCode::FORBIDDEN, "{} {}", r.method, r.path);
        }
    }
    assert_eq!((a, b), (state_of(&w.p.db).await, state_of(&w.guest_state.db).await));

    // Without a session, or with the one of another user on the same device, there is nothing.
    let public = ["/health", "/session", "/setup"];
    for r in w.done.iter().filter(|r| !public.contains(&r.route.as_str())) {
        let (status, _) = send(&w.p, "", r).await;
        assert_eq!(status, StatusCode::UNAUTHORIZED, "{} {}", r.method, r.path);
        let mut request = http_request(&r.method, &r.path, &w.guest, &r.body);
        let admin = w.p.state.user.parse().unwrap();
        request.headers_mut().insert(session::USER_HEADER, admin);
        let status = w.p.app.clone().oneshot(request).await.unwrap().status();
        assert_eq!(status, StatusCode::CONFLICT, "{} {}", r.method, r.path);
    }

    let mut missing = declared();
    for r in &w.done {
        missing.remove(&(r.method.clone(), r.route.clone()));
    }
    // Tried on their own: they open and close the session of the test.
    for method in ["POST", "DELETE"] {
        assert!(missing.remove(&(method.to_owned(), "/session".to_owned())));
    }
    assert!(missing.is_empty(), "routes nobody tried with two users: {missing:?}");
}

fn as_user(p: &TestApp, cookie: &str) -> TestAppView {
    TestAppView { app: p.app.clone(), cookie: cookie.to_owned() }
}

struct TestAppView {
    app: axum::Router,
    cookie: String,
}

impl TestAppView {
    async fn request(&self, method: &str, path: &str, body: Value) -> (StatusCode, Value) {
        let r = self
            .app
            .clone()
            .oneshot(http_request(method, path, &self.cookie, &body))
            .await
            .unwrap();
        let status = r.status();
        let bytes = r.into_body().collect().await.unwrap().to_bytes();
        (status, serde_json::from_slice(&bytes).unwrap_or(Value::Null))
    }
}

#[tokio::test]
async fn the_administrator_invites_and_closes_the_door() {
    let mut p = TestApp::logged_in().await;
    let v = p.ok("POST", "/api/users", json!({ "name": " Alex " })).await;
    let (user, code) = (text(&v["user"]["id"]), v["code"].clone());
    assert_eq!((&v["user"]["name"], &v["user"]["invited"]), (&json!("Alex"), &json!(true)));
    let (status, e) = p.request("POST", "/api/users", json!({ "name": "alex" })).await;
    assert_eq!((status, &e["code"]), (StatusCode::CONFLICT, &json!("user_name_taken")));
    for bad in ["", "  ", "a\nb"] {
        let r = p.request("POST", "/api/users", json!({ "name": bad })).await;
        assert_eq!(r.0, StatusCode::UNPROCESSABLE_ENTITY);
    }

    // Until the password is created nobody gets in with that name.
    let login = json!({ "name": "Alex", "password": PASSWORD });
    let anyone = as_user(&p, "");
    assert_eq!(
        anyone.request("POST", "/api/session", login.clone()).await.1["code"],
        "wrong_password"
    );
    let admin = p.cookie.clone();
    p.open("/api/setup", json!({ "code": code, "password": PASSWORD, "device": "Phone" })).await;
    let guest = std::mem::replace(&mut p.cookie, admin);
    let guest = as_user(&p, &guest);
    let (_, v) = guest.request("GET", "/api/session", Value::Null).await;
    assert_eq!(v["user"], json!({ "id": user, "name": "Alex", "admin": false }));
    assert_eq!(guest.request("GET", "/api/accounts", Value::Null).await.1, json!([]));
    // The code worked once.
    let again = json!({ "code": code, "password": PASSWORD });
    assert_eq!(anyone.request("POST", "/api/setup", again).await.1["code"], "wrong_setup_code");

    // The name is written as each one remembers it, and there is only one administrator.
    assert_eq!(
        anyone
            .request("POST", "/api/session", with(login.clone(), json!({ "name": "ALEX" })))
            .await
            .0,
        StatusCode::OK
    );
    for (method, path, body) in [
        ("GET", "/api/users".to_owned(), Value::Null),
        ("POST", "/api/users".to_owned(), json!({ "name": "Other" })),
        ("PUT", format!("/api/users/{user}"), json!({ "active": true })),
        ("POST", format!("/api/users/{user}/code"), Value::Null),
    ] {
        let (status, v) = guest.request(method, &path, body).await;
        assert_eq!((status, &v["code"]), (StatusCode::FORBIDDEN, &json!("admin_only")));
    }

    // Deactivated: out at once, also from the app, and in again with everything.
    let path = format!("/api/users/{user}");
    let v = p.ok("PUT", &path, json!({ "active": false })).await;
    assert_eq!(v[1]["active"], false);
    assert_eq!(
        guest.request("GET", "/api/accounts", Value::Null).await.0,
        StatusCode::UNAUTHORIZED
    );
    assert_eq!(
        anyone.request("POST", "/api/session", login.clone()).await.1["code"],
        "user_inactive"
    );
    assert_eq!(p.hub.people().await.len(), 1);
    p.ok("PUT", &path, json!({ "active": true })).await;
    assert_eq!(anyone.request("POST", "/api/session", login.clone()).await.0, StatusCode::OK);

    // A new code closes the sessions and forgets the password. It lasts a week.
    let v = p.ok("POST", &format!("{path}/code"), Value::Null).await;
    assert_eq!(anyone.request("POST", "/api/session", login).await.1["code"], "wrong_password");
    p.clock.fetch_add(7 * 24 * 3600 + 1, Ordering::Relaxed);
    let late = json!({ "code": v["code"], "password": PASSWORD });
    assert_eq!(anyone.request("POST", "/api/setup", late).await.1["code"], "wrong_setup_code");

    // The administrator cannot be left outside from here.
    let me = format!("/api/users/{}", p.state.user);
    assert_eq!(p.request("PUT", &me, json!({ "active": false })).await.0, StatusCode::FORBIDDEN);
    assert_eq!(
        p.request("POST", &format!("{me}/code"), Value::Null).await.0,
        StatusCode::FORBIDDEN
    );
}

#[tokio::test]
async fn a_browser_says_whose_data_it_writes() {
    let mut p = TestApp::logged_in().await;
    let v = p.ok("POST", "/api/users", json!({ "name": "Alex" })).await;
    let admin = p.cookie.clone();
    p.open("/api/setup", json!({ "code": v["code"], "password": PASSWORD })).await;
    let guest = std::mem::replace(&mut p.cookie, admin);

    // A tab from before there were several users has something of the first one still to be sent.
    let account = json!({ "id": id(), "name": "One", "kind": "bank", "currency": "COP",
        "charges_gmf": false, "opening_balance": 0, "opening_date": "2027-01-01" });
    let r = as_user(&p, &guest).request("POST", "/api/accounts", account.clone()).await;
    assert_eq!((r.0, &r.1["code"]), (StatusCode::CONFLICT, &json!("other_user")));
    // Reading is allowed: a download is a link, and it cannot say anything.
    let r = as_user(&p, &guest).request("GET", "/api/transactions/export", Value::Null).await;
    assert_eq!(r.0, StatusCode::OK);
    let mut request = http_request("POST", "/api/accounts", &guest, &account);
    let user = v["user"]["id"].as_str().unwrap().parse().unwrap();
    request.headers_mut().insert(session::USER_HEADER, user);
    assert_eq!(p.app.clone().oneshot(request).await.unwrap().status(), StatusCode::OK);
    // The administrator goes on in that same tab.
    p.account("One", "COP", 0).await;
}

#[tokio::test]
async fn each_one_has_their_own_attempts_and_sessions() {
    let mut p = TestApp::logged_in().await;
    let (guest, _) = p.guest("Alex").await;
    let anyone = as_user(&p, "");
    let bad = json!({ "name": "Alex", "password": "other" });
    for _ in 0..5 {
        assert_eq!(
            anyone.request("POST", "/api/session", bad.clone()).await.0,
            StatusCode::UNPROCESSABLE_ENTITY
        );
    }
    assert_eq!(anyone.request("POST", "/api/session", bad).await.0, StatusCode::TOO_MANY_REQUESTS);
    // The others get in as always, by name or, as the earlier versions ask for it, without one.
    for name in [json!({ "name": "Admin" }), json!({})] {
        let login = with(json!({ "password": PASSWORD, "device": "Phone" }), name);
        assert_eq!(anyone.request("POST", "/api/session", login).await.0, StatusCode::OK);
    }

    let list = p.ok("GET", "/api/sessions", Value::Null).await;
    let list = list.as_array().unwrap();
    assert_eq!(list.len(), 3);
    assert_eq!(list.iter().filter(|s| s["current"] == true).count(), 1);
    let current = list.iter().find(|s| s["current"] == true).unwrap();
    // Not even knowing it can the session of another be closed.
    let guest = as_user(&p, &guest);
    for kind in ["sessions", "devices"] {
        for s in list {
            let path = format!("/api/{kind}/{}", s["id"].as_str().unwrap());
            assert_eq!(guest.request("DELETE", &path, Value::Null).await.0, StatusCode::OK);
        }
    }
    assert_eq!(p.ok("GET", "/api/sessions", Value::Null).await.as_array().unwrap().len(), 3);

    // Changing the password asks for the current one and leaves only this session.
    let new = "another made-up password";
    let wrong = json!({ "current": "other", "password": new });
    assert_eq!(p.request("PUT", "/api/me/password", wrong).await.1["code"], "wrong_password");
    let v = p.ok("PUT", "/api/me/password", json!({ "current": PASSWORD, "password": new })).await;
    assert_eq!((v.as_array().unwrap().len(), &v[0]["id"]), (1, &current["id"]));
    assert_eq!(guest.request("GET", "/api/accounts", Value::Null).await.0, StatusCode::OK);
    p.open("/api/session", json!({ "password": new })).await;
    let v = p.ok("PUT", "/api/me", json!({ "name": "Sam" })).await;
    assert_eq!(v["name"], "Sam");
    p.open("/api/session", json!({ "name": "sam", "password": new })).await;
}

/// The version before there were users, as it left its database.
async fn single(folder: &Path) -> (String, String) {
    let db = Db::open(folder, &folder.join("backups"), NOW).unwrap();
    // A hash made by the server itself.
    let p = TestApp::logged_in().await;
    let hash: String = p
        .hub
        .system
        .read(|c| Ok(c.query_row("SELECT password FROM users", [], |f| f.get(0))?))
        .await
        .unwrap();
    db.write(move |c| {
        c.execute("INSERT INTO settings VALUES ('password', ?1)", [hash])?;
        for (token, generation, device) in [("good", "1", None), ("phone", "1", Some("Phone")), ("old", "0", None)] {
            c.execute(
                "INSERT INTO sessions VALUES (?1, ?2, ?3, ?4, ?5, ?6)",
                rusqlite::params![fingerprint(token), generation, NOW - 9, NOW + 99_999, device, device.map(|_| NOW - 9)],
            )?;
        }
        c.execute("INSERT INTO conversations VALUES ('talk', 'Talk', 1, 1)", [])?;
        c.execute(
            "INSERT INTO discord VALUES (1, 'sealed', '900', 'Banker', '1001', 'Alex', NULL, NULL, 'talk')",
            [],
        )?;
        for (id, amount) in [("one", 123_456_78), ("two", -9_99)] {
            c.execute("INSERT INTO accounts (id, name, kind, currency) VALUES (?1, ?1, 'bank', 'COP')", [id])?;
            c.execute(
                "INSERT INTO transactions (id, date, kind, request_fingerprint, created_at, updated_at) VALUES (?1, '2027-01-01', 'opening', 'x', 1, 1)",
                [id],
            )?;
            c.execute(
                "INSERT INTO entries (transaction_id, account_id, amount, role) VALUES (?1, ?1, ?2, 'main')",
                rusqlite::params![id, amount],
            )?;
        }
        Ok(())
    })
    .await
    .unwrap();
    let state = state_of(&db).await;
    (state, folder.display().to_string())
}

fn fingerprint(token: &str) -> String {
    use sha2::{Digest, Sha256};
    hex::encode(Sha256::digest(token.as_bytes()))
}

async fn open(folder: &Path) -> (Hub, TestAppView) {
    let clock =
        keel_infrastructure::clock::Clock::with(|| jiff::Timestamp::from_second(NOW).unwrap())
            .unwrap();
    let hub = Hub::open(config(folder), clock).await.unwrap();
    let app = keel_infrastructure::web::create_app(hub.clone());
    (hub, TestAppView { app, cookie: String::new() })
}

#[tokio::test]
async fn the_keel_of_one_person_becomes_the_first_user() {
    let dir = tempfile::tempdir().unwrap();
    let (before, _) = single(dir.path()).await;
    let (hub, mut app) = open(dir.path()).await;
    let first = hub.people().await.remove(0);
    // Not a single row of the finances changes, so the version before can go on with them.
    assert_eq!(state_of(&first.db).await, before);
    let copies: Vec<_> = std::fs::read_dir(dir.path().join("backups"))
        .unwrap()
        .map(|f| f.unwrap().path())
        .filter(|f| f.to_string_lossy().contains("before-users"))
        .collect();
    assert_eq!(copies.len(), 1);
    assert_eq!(dump(&Connection::open(&copies[0]).unwrap()), before);

    // Whoever was in stays in, and the closed sessions stay closed.
    for (token, status) in [("good", 200), ("phone", 200), ("old", 401)] {
        app.cookie = format!("keel_session={token}");
        assert_eq!(app.request("GET", "/api/accounts", Value::Null).await.0.as_u16(), status);
    }
    app.cookie = "keel_session=phone".into();
    let v = app.request("GET", "/api/session", Value::Null).await.1;
    assert_eq!((&v["user"]["name"], &v["user"]["admin"]), (&json!("admin"), &json!(true)));
    let v = app.request("GET", "/api/accounts", Value::Null).await.1;
    assert_eq!((&v[0]["balance"], &v[1]["balance"]), (&json!(123_456_78), &json!(-9_99)));
    let v = app.request("GET", "/api/discord", Value::Null).await.1;
    assert_eq!((&v["linked"], &v["bot_name"]), (&json!("Alex"), &json!("Banker")));
    assert_eq!(
        app.request("POST", "/api/session", json!({ "password": PASSWORD })).await.0,
        StatusCode::OK
    );

    // It happens only once.
    app.request("PUT", "/api/me", json!({ "name": "Sam" })).await;
    drop((hub, first));
    let (_, mut app) = open(dir.path()).await;
    app.cookie = "keel_session=phone".into();
    assert_eq!(app.request("GET", "/api/session", Value::Null).await.1["user"]["name"], "Sam");
}

fn sum(file: &Path) -> i64 {
    let c = Connection::open(file).unwrap();
    c.query_row("SELECT coalesce(sum(amount), 0) FROM entries", [], |f| f.get(0)).unwrap()
}

#[tokio::test]
async fn old_and_new_backups_are_restored_where_they_belong() {
    let dir = tempfile::tempdir().unwrap();
    single(dir.path()).await;
    let old = dir.path().join("old.db");
    let c = Connection::open(dir.path().join("keel.db")).unwrap();
    c.execute("VACUUM INTO ?1", [old.to_str().unwrap()]).unwrap();
    let clock = keel_infrastructure::clock::Clock::system().unwrap();

    // An old one in a new installation: one gets in with the password it had.
    let new = tempfile::tempdir().unwrap();
    let there = config(new.path());
    assert!(backups::restore(&there, &old, &clock, Some("Alex")).is_err());
    backups::restore(&there, &old, &clock, None).unwrap();
    let (_, app) = open(new.path()).await;
    assert_eq!(
        app.request("POST", "/api/session", json!({ "password": PASSWORD })).await.0,
        StatusCode::OK
    );
    assert_eq!(sum(&new.path().join("keel.db")), 123_456_78 - 9_99);

    // The one of a user goes back only to that user.
    let p = TestApp::logged_in().await;
    let mine = p.account("One", "COP", 7_000).await;
    let (guest, user) = p.guest("Alex").await;
    let state = p.hub.person(&user).await.unwrap();
    let a = json!({ "id": id(), "name": "Two", "kind": "bank", "currency": "COP", "charges_gmf": false,
        "opening_balance": 5_000, "opening_date": "2027-01-01" });
    let guest = as_user(&p, &guest);
    guest.request("POST", "/api/accounts", a.clone()).await;
    backups::daily(&p.hub).await;
    let file = p.folder().join("backups/users").join(&user).join("keel-2027-03-15.db");
    assert_eq!(sum(&file), 5_000);
    // It has no password, neither the one of the first user.
    let own = p.folder().join("backups/keel-2027-03-15.db");
    for f in [&file, &own] {
        let c = Connection::open(f).unwrap();
        let n: i64 = c
            .query_row("SELECT count(*) FROM settings WHERE key = 'password'", [], |f| f.get(0))
            .unwrap();
        assert_eq!(n, 0);
    }
    guest.request("POST", "/api/accounts", with(a, json!({ "id": id(), "name": "Three" }))).await;
    drop(state);
    let config = config(p.folder());
    backups::restore(&config, &file, &clock, Some("alex")).unwrap();
    assert_eq!(sum(&p.folder().join("users").join(&user).join("keel.db")), 5_000);
    assert_eq!(p.balance(&mine).await, 7_000);

    // And the users themselves, with their passwords.
    let system = p.folder().join("backups/system/keel-2027-03-15.db");
    let empty = tempfile::tempdir().unwrap();
    let there = common::config(empty.path());
    backups::restore(&there, &system, &clock, None).unwrap();
    backups::restore(&there, &file, &clock, Some("Alex")).unwrap();
    let (_, mut app) = open(empty.path()).await;
    let r =
        http_request("POST", "/api/session", "", &json!({ "name": "Alex", "password": PASSWORD }));
    let r = app.app.clone().oneshot(r).await.unwrap();
    app.cookie = r.headers()["set-cookie"].to_str().unwrap().split(';').next().unwrap().to_owned();
    assert_eq!(app.request("GET", "/api/accounts", Value::Null).await.1[0]["name"], "Two");
}

#[tokio::test(flavor = "multi_thread", worker_threads = 2)]
async fn the_tasks_attend_everyone_and_ask_for_each_price_once() {
    use axum::{Json, Router, extract::State, routing::get};
    let asked = std::sync::Arc::new(std::sync::atomic::AtomicUsize::new(0));
    let source = Router::new()
        .route(
            "/32sa-8pi3.json",
            get(|State(n): State<std::sync::Arc<std::sync::atomic::AtomicUsize>>| async move {
                n.fetch_add(1, Ordering::Relaxed);
                Json(json!([{ "valor": "3450.9", "vigenciadesde": "2027-03-13T00:00:00.000" }]))
            }),
        )
        .with_state(asked.clone());
    let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
    let url = format!("http://{}", listener.local_addr().unwrap());
    tokio::spawn(async move { axum::serve(listener, source).await.unwrap() });
    let mut p = TestApp::logged_in().await;
    p.prices_from(&url).await;
    let (guest, _) = p.guest("Alex").await;
    let (off, off_id) = p.guest("Off").await;
    let users = [as_user(&p, &p.cookie.clone()), as_user(&p, &guest), as_user(&p, &off)];
    for u in &users {
        let account = id();
        let a = json!({ "id": account, "name": "Dollars", "kind": "bank", "currency": "USD", "charges_gmf": false,
            "opening_balance": 100_00, "opening_date": "2027-01-01" });
        assert_eq!(u.request("POST", "/api/accounts", a).await.0, StatusCode::OK);
        let s = json!({ "id": id(), "amount": 5_00, "name": "Monthly", "kind": "expense", "account_id": account,
            "to_account_id": null, "category_id": null, "charges_gmf": false, "subscription": true,
            "automatic": true, "recurrence": { "start": "2027-04-01", "unit": "month", "every": 1,
                "month_end": false, "until": null } });
        assert_eq!(u.request("POST", "/api/schedules", s).await.0, StatusCode::OK);
    }
    p.ok("PUT", &format!("/api/users/{off_id}"), json!({ "active": false })).await;
    assert!(prices::sync(&p.hub.people().await, true).await.unwrap());
    assert_eq!(asked.load(Ordering::Relaxed), 1);

    p.clock.fetch_add(20 * 24 * 3600, Ordering::Relaxed);
    p.hub.start_tasks();
    for u in &users[..2] {
        assert_eq!(u.request("GET", "/api/rates", Value::Null).await.1[0]["rate"], "3450.9");
        wait_for_scheduled_expense(u).await;
    }
    // Nothing happens for whoever is out.
    let off = p.hub.person(&off_id).await.unwrap();
    let n: i64 = off
        .db
        .read(|c| Ok(c.query_row("SELECT count(*) FROM schedule_occurrences", [], |f| f.get(0))?))
        .await
        .unwrap();
    assert_eq!(n, 0);
}

/// A page that is closed or reloaded while the finances of someone are opened for the first time.
#[tokio::test(flavor = "multi_thread")]
async fn leaving_while_it_opens_does_not_break_the_next_request() {
    let a = TestApp::new().await;
    for wait in 0..12 {
        let person = id();
        let new = person.clone();
        a.hub
            .system
            .write(move |c| {
                c.execute(
                    "INSERT INTO users (id, name, admin, created_at) VALUES (?1, ?1, 0, ?2)",
                    rusqlite::params![new, NOW],
                )?;
                Ok(())
            })
            .await
            .unwrap();
        let left = tokio::time::timeout(Duration::from_millis(wait), a.hub.person(&person)).await;
        drop(left);
        assert!(a.hub.person(&person).await.is_ok(), "after {wait} ms");
    }
}

async fn wait_for_scheduled_expense(u: &TestAppView) {
    let mut recorded = false;
    for _ in 0..300 {
        let v = u.request("GET", "/api/transactions?kind=expense", Value::Null).await.1;
        recorded = v["transactions"].as_array().unwrap().len() == 1;
        if recorded {
            break;
        }
        tokio::time::sleep(Duration::from_millis(10)).await;
    }
    assert!(recorded, "nobody recorded the scheduled one");
}
