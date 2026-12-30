//! Goals, budgets and loans end to end. All data is made up.

#![allow(clippy::unwrap_used, clippy::inconsistent_digit_grouping)]

use crate::common;

use axum::http::StatusCode;
use common::*;
use serde_json::{Value, json};
use uuid::Uuid;

fn id() -> String {
    Uuid::now_v7().to_string()
}

fn code(v: &Value) -> &str {
    v["code"].as_str().unwrap()
}

fn text(v: &Value) -> &str {
    v.as_str().unwrap()
}

async fn goal(p: &TestApp, name: &str, target: i64, deadline: Option<&str>) -> String {
    let id = id();
    let g = json!({ "id": id, "currency": "COP", "name": name, "kind": "saving", "target": target,
        "months": null, "deadline": deadline });
    p.ok("POST", "/api/goals", g.clone()).await;
    // The same request, again.
    p.ok("POST", "/api/goals", g).await;
    id
}

async fn goals(p: &TestApp) -> Value {
    p.ok("GET", "/api/goals", Value::Null).await
}

async fn find(p: &TestApp, id: &str) -> Value {
    let v = goals(p).await;
    let all = v["goals"].as_array().unwrap().iter().chain(v["closed"].as_array().unwrap());
    all.into_iter().find(|g| g["id"] == id).unwrap().clone()
}

fn amount(account: &str, amount: i64) -> Value {
    json!({ "account_id": account, "share": { "by": "amount", "amount": amount } })
}

fn percent(account: &str, percent: &str) -> Value {
    json!({ "account_id": account, "share": { "by": "percent", "percent": percent } })
}

async fn share(p: &TestApp, id: &str, shares: Value) -> (StatusCode, Value) {
    let version = find(p, id).await["version"].clone();
    let body = json!({ "version": version, "shares": shares });
    p.request("PUT", &format!("/api/goals/{id}/shares"), body).await
}

/// What each account hands out never exceeds what it is worth, and what is handed out is what the
/// goals have. Returns what is left without a goal.
async fn nothing_twice(p: &TestApp) -> i64 {
    let v = goals(p).await;
    let accounts = p.ok("GET", "/api/accounts", Value::Null).await;
    let mut free = 0;
    for a in v["accounts"].as_array().unwrap() {
        let covered: i64 = v["goals"]
            .as_array()
            .unwrap()
            .iter()
            .flat_map(|g| g["places"].as_array().unwrap())
            .filter(|x| x["account_id"] == a["account_id"])
            .map(|x| x["covered"].as_i64().unwrap())
            .sum();
        let real = accounts.as_array().unwrap().iter().find(|x| x["id"] == a["account_id"]);
        let value = real.unwrap()["value"].as_i64().unwrap().max(0);
        assert!(covered <= value, "{covered} of {value}");
        assert_eq!(a["assigned"], covered);
        assert_eq!(a["free"], value - covered);
        free += value - covered;
    }
    free
}

#[tokio::test]
async fn a_goal_is_spread_over_several_accounts() {
    let mut p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 2_000_000_00).await;
    let cash = p.account("Cash box", "COP", 300_000_00).await;
    let trip = goal(&p, "Trip", 1_800_000_00, Some("2027-09-15")).await;
    let (s, g) = share(&p, &trip, json!([percent(&bank, "25"), amount(&cash, 100_000_00)])).await;
    assert_eq!(s, StatusCode::OK, "{g}");
    assert_eq!(
        (g["saved"].as_i64(), g["missing"].as_i64()),
        (Some(600_000_00), Some(1_200_000_00))
    );
    // Six whole months.
    assert_eq!(g["monthly"], 200_000_00);
    assert_eq!(nothing_twice(&p).await, 1_700_000_00);

    // The percentage grows with its account; the amount does not.
    p.ok("POST", "/api/transactions", tx("income", &bank, 1_000_000_00, "2027-03-15")).await;
    p.ok("POST", "/api/transactions", tx("income", &cash, 50_000_00, "2027-03-15")).await;
    assert_eq!(find(&p, &trip).await["saved"], 850_000_00);
    // It is neither income nor an expense, and it does not move the balance.
    assert_eq!(p.balance(&bank).await, 3_000_000_00);

    p.go_to("2027-10-01").await;
    assert_eq!(find(&p, &trip).await["monthly"], 950_000_00, "past its date, all that is missing");
}

#[tokio::test]
async fn no_peso_is_assigned_twice() {
    let p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 1_000_000_00).await;
    let a = goal(&p, "Bicycle", 900_000_00, Some("2027-06-01")).await;
    let b = goal(&p, "Computer", 3_000_000_00, None).await;
    share(&p, &a, json!([amount(&bank, 600_000_00)])).await;

    let (s, v) = share(&p, &b, json!([amount(&bank, 400_000_01)])).await;
    assert_eq!((s, code(&v)), (StatusCode::UNPROCESSABLE_ENTITY, "goal_over_assigned"));
    assert_eq!(v["account"], "Bank");
    let (s, _) = share(&p, &b, json!([percent(&bank, "40.0001")])).await;
    assert_eq!(s, StatusCode::UNPROCESSABLE_ENTITY);
    assert_eq!(find(&p, &b).await["saved"], 0, "nothing was half saved");
    let (s, _) = share(&p, &b, json!([amount(&bank, 400_000_00)])).await;
    assert_eq!(s, StatusCode::OK);
    assert_eq!(nothing_twice(&p).await, 0);

    // The account falls: the one without a date goes short, and it says so.
    p.ok("POST", "/api/transactions", tx("expense", &bank, 700_000_00, "2027-03-15")).await;
    assert_eq!(nothing_twice(&p).await, 0);
    let (x, y) = (find(&p, &a).await, find(&p, &b).await);
    assert_eq!((x["saved"].as_i64(), x["short"].as_i64()), (Some(300_000_00), Some(300_000_00)));
    assert_eq!((y["saved"].as_i64(), y["short"].as_i64()), (Some(0), Some(400_000_00)));
    // It can only ask for less.
    let (s, _) = share(&p, &b, json!([amount(&bank, 400_000_01)])).await;
    assert_eq!(s, StatusCode::UNPROCESSABLE_ENTITY);
    let (s, _) = share(&p, &b, json!([amount(&bank, 100_000_00)])).await;
    assert_eq!(s, StatusCode::OK);

    // Overdrawn, there is nothing to hand out.
    p.ok("POST", "/api/transactions", tx("expense", &bank, 900_000_00, "2027-03-15")).await;
    assert_eq!(nothing_twice(&p).await, 0);
    assert_eq!(goals(&p).await["totals"][0]["assigned"], 0);
}

#[tokio::test]
async fn two_devices_cannot_take_the_same_money() {
    let p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 1_000_000_00).await;
    let a = goal(&p, "One", 900_000_00, None).await;
    let b = goal(&p, "Two", 900_000_00, None).await;
    let all = || json!([amount(&bank, 800_000_00)]);
    let (x, y) = tokio::join!(share(&p, &a, all()), share(&p, &b, all()));
    let accepted = [x.0, y.0].iter().filter(|s| **s == StatusCode::OK).count();
    assert_eq!(accepted, 1);
    assert_eq!(nothing_twice(&p).await, 200_000_00);

    // And an old version does not overwrite a new one.
    let body = json!({ "version": 1, "shares": [] });
    let winner = if x.0 == StatusCode::OK { &a } else { &b };
    let (s, v) = p.request("PUT", &format!("/api/goals/{winner}/shares"), body).await;
    assert_eq!((s, code(&v)), (StatusCode::CONFLICT, "goal_changed"));
}

#[tokio::test]
async fn percentages_never_exceed_the_whole() {
    let p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 0).await;
    let a = goal(&p, "One", 900_000_00, None).await;
    let b = goal(&p, "Two", 900_000_00, None).await;
    // With nothing in it, both ask for zero: they still cannot add up to more than everything.
    assert_eq!(share(&p, &a, json!([percent(&bank, "60")])).await.0, StatusCode::OK);
    assert_eq!(
        share(&p, &b, json!([percent(&bank, "50")])).await.0,
        StatusCode::UNPROCESSABLE_ENTITY
    );
    assert_eq!(share(&p, &b, json!([percent(&bank, "40")])).await.0, StatusCode::OK);
    for cents in [1, 2, 3, 99, 1_000_01] {
        p.ok("POST", "/api/transactions", tx("income", &bank, cents, "2027-03-15")).await;
        nothing_twice(&p).await;
    }
}

#[tokio::test]
async fn debts_and_other_currencies_hold_no_goals() {
    let p = TestApp::logged_in().await;
    let dollars = p.account("Dólares", "USD", 500_00).await;
    let card = id();
    p.ok("POST", "/api/accounts", json!({ "id": card, "name": "Visa", "kind": "card",
        "currency": "COP", "charges_gmf": false, "opening_balance": 10_000_00, "opening_date": "2027-01-01" })).await;
    let bank = p.account("Bank", "COP", 100_000_00).await;
    let g = goal(&p, "One", 900_000_00, None).await;
    for shares in [
        json!([amount(&dollars, 1)]),
        json!([amount(&card, 1)]),
        json!([amount(&bank, 0)]),
        json!([percent(&bank, "101")]),
        json!([amount(&bank, 1), amount(&bank, 1)]),
    ] {
        let (s, v) = share(&p, &g, shares.clone()).await;
        assert_eq!((s, code(&v)), (StatusCode::UNPROCESSABLE_ENTITY, "invalid_goal"), "{shares}");
    }
    let names: Vec<_> = goals(&p).await["accounts"]
        .as_array()
        .unwrap()
        .iter()
        .map(|a| text(&a["name"]).to_owned())
        .collect();
    assert_eq!(names, ["Dólares", "Bank"]);

    // An archived account lets go of the money it had for a goal.
    let empty = p.account("Old", "COP", 0).await;
    share(&p, &g, json!([percent(&empty, "50"), amount(&bank, 5_00)])).await;
    p.ok(
        "PUT",
        &format!("/api/accounts/{empty}"),
        json!({ "version": 1, "name": "Old",
        "kind": "bank", "charges_gmf": false, "archived": true }),
    )
    .await;
    assert_eq!(find(&p, &g).await["places"].as_array().unwrap().len(), 1);
}

#[tokio::test]
async fn the_emergency_fund_goes_first_and_is_only_one() {
    let mut p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 9_000_000_00).await;
    for (day, cost) in
        [("2027-01-01", 900_000_00), ("2027-02-10", 1_100_000_00), ("2027-03-02", 7_00)]
    {
        p.ok("POST", "/api/transactions", tx("expense", &bank, cost, day)).await;
    }
    // January and February are complete; March is not.
    assert_eq!(goals(&p).await["totals"][0]["monthly_expenses"], 1_000_000_00);
    let soon = goal(&p, "Gift", 5_000_000_00, Some("2027-04-01")).await;
    share(&p, &soon, json!([amount(&bank, 4_000_000_00)])).await;
    let fund = json!({ "id": id(), "currency": "COP", "name": "Rainy day", "kind": "emergency",
        "target": 3_000_000_00, "months": 3, "deadline": null });
    let made = p.ok("POST", "/api/goals", fund.clone()).await;
    let fund_id = text(&made["id"]).to_owned();
    let (_, g) = share(&p, &fund_id, json!([amount(&bank, 2_500_000_00)])).await;
    assert_eq!(g["covers"], 25);
    p.ok("POST", "/api/transactions", tx("expense", &bank, 4_000_000_00, "2027-03-15")).await;
    assert_eq!(find(&p, &fund_id).await["short"], 0);
    assert!(find(&p, &soon).await["short"].as_i64().unwrap() > 0);
    nothing_twice(&p).await;

    let (s, v) = p.request("POST", "/api/goals", with(fund, json!({ "id": id() }))).await;
    assert_eq!((s, code(&v)), (StatusCode::CONFLICT, "emergency_fund_exists"));
    // It still works after a restart.
    p.restart().await;
    assert_eq!(find(&p, &fund_id).await["saved"], 2_500_000_00);
}

#[tokio::test]
async fn a_goal_ends_with_its_purchase_only_once() {
    let p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 1_000_000_00).await;
    let bike = goal(&p, "Bicycle", 800_000_00, None).await;
    share(&p, &bike, json!([amount(&bank, 800_000_00)])).await;
    let path = format!("/api/goals/{bike}/closing");
    let purchase =
        with(tx("expense", &bank, 750_000_00, "2027-03-14"), json!({ "description": "Bicycle" }));
    let body =
        json!({ "date": "2027-03-14", "purchase": { "source": "new", "transaction": purchase } });
    let (x, y) = tokio::join!(p.ok("PUT", &path, body.clone()), p.ok("PUT", &path, body));
    assert_eq!(x["closing"], y["closing"]);
    assert_eq!(p.balance(&bank).await, 250_000_00);
    let g = find(&p, &bike).await;
    assert_eq!(
        g["closing"],
        json!({ "date": "2027-03-14", "amount": 800_000_00, "transaction_id": purchase["id"], "spent": 750_000_00 })
    );
    assert_eq!(nothing_twice(&p).await, 250_000_00);
    let (s, v) = share(&p, &bike, json!([amount(&bank, 1)])).await;
    assert_eq!((s, code(&v)), (StatusCode::CONFLICT, "goal_closed"));

    // Undoing it takes the purchase back and the money returns to its goal.
    p.ok("DELETE", &path, Value::Null).await;
    assert_eq!(p.balance(&bank).await, 1_000_000_00);
    assert_eq!(find(&p, &bike).await["saved"], 800_000_00);

    // Closed without buying anything, another goal takes the money: opening it does not assign it again.
    p.ok("PUT", &path, json!({ "date": "2027-03-15", "purchase": null })).await;
    let other = goal(&p, "Scooter", 5_000_000_00, None).await;
    share(&p, &other, json!([amount(&bank, 900_000_00)])).await;
    p.ok("DELETE", &path, Value::Null).await;
    assert_eq!(find(&p, &bike).await["places"], json!([]));
    assert_eq!(find(&p, &other).await["saved"], 900_000_00);
    assert_eq!(nothing_twice(&p).await, 100_000_00);
}

#[tokio::test]
async fn a_goal_ends_with_an_expense_that_already_existed() {
    let p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 1_000_000_00).await;
    let g = goal(&p, "Fridge", 800_000_00, None).await;
    let income = tx("income", &bank, 5_00, "2027-03-10");
    let expense = tx("expense", &bank, 600_000_00, "2027-03-10");
    p.ok("POST", "/api/transactions", income.clone()).await;
    p.ok("POST", "/api/transactions", expense.clone()).await;
    let path = format!("/api/goals/{g}/closing");
    let with_tx = |t: &Value| json!({ "date": "2027-03-15", "purchase": { "source": "existing", "transaction_id": t["id"] } });
    let (s, v) = p.request("PUT", &path, with_tx(&income)).await;
    assert_eq!((s, code(&v)), (StatusCode::UNPROCESSABLE_ENTITY, "transaction_does_not_match"));
    let closed = p.ok("PUT", &path, with_tx(&expense)).await;
    assert_eq!(closed["closing"]["date"], "2027-03-10");
    p.ok("DELETE", &path, Value::Null).await;
    assert_eq!(p.balance(&bank).await, 400_005_00, "it was not recorded here: it stays");
    let tomorrow = json!({ "date": "2027-03-16", "purchase": null });
    assert_eq!(code(&p.request("PUT", &path, tomorrow).await.1), "future_date");
    let version = find(&p, &g).await["version"].clone();
    p.ok("DELETE", &format!("/api/goals/{g}?version={version}"), Value::Null).await;
    assert_eq!(goals(&p).await["goals"], json!([]));
}

async fn budget(
    p: &TestApp,
    category: &str,
    from: &str,
    amount: Option<i64>,
) -> (StatusCode, Value) {
    let b = json!({ "category_id": category, "currency": "COP", "from": from, "amount": amount });
    p.request("PUT", "/api/budgets", b).await
}

async fn spend(p: &TestApp, account: &str, category: Option<&str>, amount: i64, date: &str) {
    let t = with(tx("expense", account, amount, date), json!({ "category_id": category }));
    p.ok("POST", "/api/transactions", t).await;
}

#[tokio::test]
async fn a_subcategory_is_part_of_the_budget_of_its_parent() {
    let p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 9_000_000_00).await;
    spend(&p, &bank, Some("mercado"), 400_000_00, "2027-03-02").await;
    spend(&p, &bank, Some("mercado"), -50_000_00, "2027-03-03").await;
    spend(&p, &bank, Some("transporte"), 100_000_00, "2027-03-04").await;
    spend(&p, &bank, Some("servicios"), 180_000_00, "2027-03-05").await;
    spend(&p, &bank, None, 20_000_00, "2027-03-06").await;
    assert_eq!(budget(&p, "cotidianos", "2027-03-20", Some(1_000_000_00)).await.0, StatusCode::OK);
    let (_, v) = budget(&p, "mercado", "2027-03-01", Some(600_000_00)).await;
    let b = &v["currencies"][0];
    assert_eq!((b["limit"].as_i64(), b["spent"].as_i64()), (Some(1_000_000_00), Some(450_000_00)));
    assert_eq!(b["outside"], 200_000_00);
    assert_eq!(b["lines"].as_array().unwrap().len(), 2);
    assert_eq!(v["days_left"], 17);
    // What the budgets see and what the month says are the same.
    let month = p.ok("GET", "/api/summary", Value::Null).await["currencies"][0]["expenses"].clone();
    assert_eq!(month, 650_000_00);

    let (s, v) = budget(&p, "transporte", "2027-03-01", Some(400_000_01)).await;
    assert_eq!((s, code(&v)), (StatusCode::UNPROCESSABLE_ENTITY, "budget_exceeds_parent"));
    assert_eq!(budget(&p, "transporte", "2027-03-01", Some(400_000_00)).await.0, StatusCode::OK);
    assert_eq!(
        budget(&p, "cotidianos", "2027-03-01", Some(999_999_99)).await.0,
        StatusCode::UNPROCESSABLE_ENTITY
    );
    let (_, v) = budget(&p, "ingresos", "2027-03-01", Some(1)).await;
    assert_eq!(code(&v), "category_mismatch");
    assert_eq!(code(&budget(&p, "mercado", "2027-03-01", Some(0)).await.1), "amount_not_positive");
}

#[tokio::test]
async fn changing_a_budget_leaves_the_earlier_months_alone() {
    let mut p = TestApp::logged_in().await;
    p.account("Bank", "COP", 9_000_000_00).await;
    let limit = async |p: &TestApp, month: &str| {
        let v = p.ok("GET", &format!("/api/budgets?month={month}"), Value::Null).await;
        v["currencies"][0]["limit"].as_i64()
    };
    budget(&p, "mercado", "2027-03-15", Some(500_00)).await;
    p.go_to("2027-05-10").await;
    budget(&p, "mercado", "2027-05-10", Some(700_00)).await;
    budget(&p, "mercado", "2027-05-10", Some(700_00)).await;
    p.go_to("2027-07-10").await;
    budget(&p, "mercado", "2027-07-10", None).await;
    for (month, expected) in [
        ("2027-02-01", None),
        ("2027-04-30", Some(500_00)),
        ("2027-06-01", Some(700_00)),
        ("2027-07-01", None),
        ("2027-08-01", None),
    ] {
        assert_eq!(limit(&p, month).await, expected, "{month}");
    }
    // One set for an earlier month also has to fit in the later ones.
    budget(&p, "cotidianos", "2027-03-01", Some(600_00)).await;
    assert_eq!(limit(&p, "2027-03-01").await, Some(500_00), "it did not fit in May");
}

fn money(account: &str) -> Value {
    json!({ "source": "new", "transaction_id": id(), "account_id": account, "charges_gmf": false })
}

fn existing(t: &Value) -> Value {
    json!({ "source": "existing", "transaction_id": t["id"] })
}

fn new_loan(name: &str, direction: &str, amount: i64, money: Value) -> Value {
    json!({ "id": id(), "name": name, "direction": direction, "currency": "COP", "amount": amount,
        "date": "2027-03-01", "annual": null, "due": null, "money": money })
}

fn payment(money: Value, amount: i64, interest: i64) -> Value {
    json!({ "money": money, "amount": amount, "date": "2027-03-15", "interest": interest, "interest_id": id() })
}

async fn worth(p: &TestApp) -> i64 {
    let v = p.ok("GET", "/api/accounts", Value::Null).await;
    v.as_array().unwrap().iter().map(|a| a["value"].as_i64().unwrap()).sum()
}

/// Income and expenses of the month.
async fn month(p: &TestApp) -> (i64, i64) {
    let v = p.ok("GET", "/api/summary", Value::Null).await["currencies"][0].clone();
    (v["income"].as_i64().unwrap_or(0), v["expenses"].as_i64().unwrap_or(0))
}

#[tokio::test]
async fn a_borrowed_loan_only_costs_its_interest() {
    let p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 500_000_00).await;
    let loan = new_loan("Cloud loan", "borrowed", 1_000_000_00, money(&bank));
    p.ok("POST", "/api/loans", loan.clone()).await;
    let l = p.ok("POST", "/api/loans", loan).await;
    assert_eq!((l["owed"].as_i64(), l["untouched"].as_bool()), (Some(1_000_000_00), Some(true)));
    assert_eq!(p.balance(&bank).await, 1_500_000_00);
    assert_eq!((worth(&p).await, month(&p).await), (500_000_00, (0, 0)));

    let path = format!("/api/loans/{}/payments", text(&l["id"]));
    let body = payment(money(&bank), 220_000_00, 20_000_00);
    let (a, b) = tokio::join!(p.ok("POST", &path, body.clone()), p.ok("POST", &path, body.clone()));
    assert_eq!(a["movements"], b["movements"]);
    assert_eq!(
        (a["owed"].as_i64(), a["repaid"].as_i64(), a["interest"].as_i64()),
        (Some(800_000_00), Some(200_000_00), Some(20_000_00))
    );
    assert_eq!(a["movements"][0]["amount"], 220_000_00);
    assert_eq!(a["movements"][0]["interest"], 20_000_00);
    assert_eq!(p.balance(&bank).await, 1_280_000_00);
    assert_eq!((worth(&p).await, month(&p).await), (480_000_00, (0, 20_000_00)));

    // Correcting the interest does not add another one.
    let tx = text(&body["money"]["transaction_id"]).to_owned();
    let fixed = json!({ "interest": 30_000_00, "interest_id": id() });
    let l = p.ok("PUT", &format!("{path}/{tx}/interest"), fixed).await;
    assert_eq!((l["owed"].as_i64(), l["interest"].as_i64()), (Some(810_000_00), Some(30_000_00)));

    let (s, v) = p.request("POST", &path, payment(money(&bank), 810_000_01, 0)).await;
    assert_eq!((s, code(&v)), (StatusCode::UNPROCESSABLE_ENTITY, "loan_overpaid"));
    let (_, v) = p.request("POST", &path, payment(money(&bank), 1_00, i64::MIN)).await;
    assert_eq!(code(&v), "amount_not_positive");

    let l = p.ok("DELETE", &format!("{path}/{tx}"), Value::Null).await;
    assert_eq!((l["owed"].as_i64(), l["interest"].as_i64()), (Some(1_000_000_00), Some(0)));
    assert_eq!((worth(&p).await, month(&p).await), (500_000_00, (0, 0)));
}

#[tokio::test]
async fn a_loan_given_comes_back_and_is_archived() {
    let p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 500_000_00).await;
    let l = p.ok("POST", "/api/loans", new_loan("Alice", "lent", 300_000_00, money(&bank))).await;
    assert_eq!((p.balance(&bank).await, worth(&p).await), (200_000_00, 500_000_00));
    // What is owed to the user is not money to set aside.
    assert_eq!(goals(&p).await["accounts"].as_array().unwrap().len(), 1);

    let path = format!("/api/loans/{}", text(&l["id"]));
    let edit = |v: &Value, archived: bool| json!({ "version": v["version"], "name": "Alice", "annual": null, "due": null, "archived": archived });
    let (_, v) = p.request("PUT", &path, edit(&l, true)).await;
    assert_eq!(code(&v), "loan_pending");
    let l = p
        .ok("POST", &format!("{path}/payments"), payment(money(&bank), 310_000_00, 10_000_00))
        .await;
    assert_eq!((l["owed"].as_i64(), l["repaid"].as_i64()), (Some(0), Some(300_000_00)));
    assert_eq!((worth(&p).await, month(&p).await), (510_000_00, (10_000_00, 0)));
    assert_eq!(p.ok("PUT", &path, edit(&l, true)).await["archived"], true);
    let (_, v) = p.request("DELETE", &format!("{path}?version=2"), Value::Null).await;
    assert_eq!(code(&v), "loan_has_movements");
}

#[tokio::test]
async fn movements_from_the_bank_become_part_of_the_loan() {
    let p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 0).await;
    let reading = json!({ "file": "statement.pdf", "readings": [{ "account_id": bank, "product": null, "cutoffs": [], "rows": [
        { "date": "2027-03-01", "description": "DESEMBOLSO CREDITO", "amount": 1_000_000_00 },
        { "date": "2027-03-10", "description": "PAGO CREDITO", "amount": -120_000_00 }] }] });
    p.ok("POST", "/api/imports/reading", reading.clone()).await;
    let list = p.ok("GET", "/api/transactions", Value::Null).await["transactions"].clone();
    let (paid, received) = (list[0].clone(), list[1].clone());
    assert_eq!(month(&p).await, (1_000_000_00, 120_000_00));
    p.ok(
        "POST",
        "/api/transactions/batch",
        json!({ "transactions": [{ "id": paid["id"], "version": paid["version"] }],
        "change": { "action": "categorize", "category_id": "compromisos" } }),
    )
    .await;

    // Typing it again is noticed before it counts twice.
    let (s, v) = p
        .request("POST", "/api/loans", new_loan("Credit", "borrowed", 1_000_000_00, money(&bank)))
        .await;
    assert_eq!((s, code(&v)), (StatusCode::CONFLICT, "loan_money_recorded"));
    let l =
        p.ok("POST", "/api/loans", new_loan("Credit", "borrowed", 1, existing(&received))).await;
    assert_eq!(l["owed"], 1_000_000_00);
    let path = format!("/api/loans/{}/payments", text(&l["id"]));
    let wrong = p.request("POST", &path, payment(existing(&received), 0, 0)).await;
    assert_eq!(code(&wrong.1), "transaction_does_not_match");
    let l = p.ok("POST", &path, payment(existing(&paid), 0, 20_000_00)).await;
    assert_eq!(l["owed"], 900_000_00);
    assert_eq!((p.balance(&bank).await, month(&p).await), (880_000_00, (0, 20_000_00)));

    // The bank's rows are still recognized.
    let again = p.ok("POST", "/api/imports/reading", reading).await;
    assert_eq!((p.balance(&bank).await, again.is_null()), (880_000_00, false));

    // Undoing the payment gives the expense back, with its category.
    p.ok("DELETE", &format!("{path}/{}", text(&paid["id"])), Value::Null).await;
    let t =
        p.ok("GET", "/api/transactions?kind=expense", Value::Null).await["transactions"].clone();
    assert_eq!(t.as_array().unwrap().len(), 1, "its interest is gone: {t}");
    assert_eq!(t[0]["entries"][0]["category_id"], "compromisos");
    assert_eq!(t[0]["entries"][0]["verified"], true);

    // Deleting the loan too: everything is as the bank said.
    let version = p.ok("GET", "/api/loans", Value::Null).await[0]["version"].clone();
    p.ok("DELETE", &format!("/api/loans/{}?version={version}", text(&l["id"])), Value::Null).await;
    assert_eq!(p.ok("GET", "/api/loans", Value::Null).await, json!([]));
    assert_eq!(month(&p).await, (1_000_000_00, 120_000_00));

    // And the import can still be undone with a loan on top of it.
    let l =
        p.ok("POST", "/api/loans", new_loan("Credit", "borrowed", 1, existing(&received))).await;
    let path = format!("/api/loans/{}/payments", text(&l["id"]));
    p.ok("POST", &path, payment(existing(&paid), 0, 20_000_00)).await;
    let import = text(&p.ok("GET", "/api/imports", Value::Null).await[0]["id"]).to_owned();
    p.ok("POST", &format!("/api/imports/{import}/undo"), Value::Null).await;
    let imports = p.ok("GET", "/api/imports", Value::Null).await;
    for i in imports.as_array().unwrap().iter().filter(|i| i["undone"] == false) {
        p.ok("POST", &format!("/api/imports/{}/undo", text(&i["id"])), Value::Null).await;
    }
    assert_eq!((p.balance(&bank).await, worth(&p).await, month(&p).await), (0, 0, (0, 0)));
}

#[tokio::test]
async fn the_interest_follows_its_payment() {
    let p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 500_000_00).await;
    // It was already there: only what is left is known.
    let l = p.ok("POST", "/api/loans", new_loan("Old", "borrowed", 400_000_00, Value::Null)).await;
    assert_eq!(worth(&p).await, 100_000_00);
    let path = format!("/api/loans/{}/payments", text(&l["id"]));
    p.ok("POST", &path, payment(money(&bank), 110_000_00, 10_000_00)).await;
    let list =
        p.ok("GET", "/api/transactions?from=2027-03-15", Value::Null).await["transactions"].clone();
    let refs: Vec<_> = list
        .as_array()
        .unwrap()
        .iter()
        .map(|t| json!({ "id": t["id"], "version": t["version"] }))
        .collect();
    assert_eq!(refs.len(), 2);
    // From the list of transactions, with both selected.
    let batch = json!({ "transactions": refs, "change": { "action": "delete" } });
    assert_eq!(p.ok("POST", "/api/transactions/batch", batch).await["applied"], 2);
    assert_eq!((worth(&p).await, month(&p).await), (100_000_00, (0, 0)));
    let transfer = list.as_array().unwrap().iter().find(|t| t["kind"] == "transfer").unwrap();
    p.ok("POST", "/api/transactions/restore", json!({ "ids": [transfer["id"]] })).await;
    let l = p.ok("GET", "/api/loans", Value::Null).await[0].clone();
    assert_eq!((l["owed"].as_i64(), l["interest"].as_i64()), (Some(300_000_00), Some(10_000_00)));
    assert_eq!(worth(&p).await, 90_000_00);

    // It is an account, but it is not handled as one.
    let edit = json!({ "version": l["version"], "name": "x", "kind": "bank", "charges_gmf": false, "archived": false });
    let (s, _) = p.request("PUT", &format!("/api/accounts/{}", text(&l["id"])), edit).await;
    assert_eq!(s, StatusCode::UNPROCESSABLE_ENTITY);
}

#[tokio::test]
async fn a_loan_is_paid_from_the_calendar_without_counting_it_twice() {
    let mut p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 900_000_00).await;
    let body = with(
        new_loan("Credit", "borrowed", 600_000_00, Value::Null),
        json!({ "due": "2027-03-30", "annual": "20" }),
    );
    let l = p.ok("POST", "/api/loans", body).await;
    let loan = text(&l["id"]).to_owned();
    assert!(l["suggested_interest"].as_i64().unwrap() > 0);
    let calendar = async |p: &TestApp| {
        p.ok("GET", "/api/calendar?from=2027-03-15&to=2027-04-14", Value::Null).await
    };
    let c = calendar(&p).await;
    assert_eq!(c["items"][0]["source"], "loan");
    assert_eq!(c["totals"][0]["to_pay"], 600_000_00);

    let schedule = id();
    p.ok("POST", "/api/schedules", json!({ "id": schedule, "name": "Cuota", "kind": "transfer", "amount": 100_000_00,
        "account_id": bank, "to_account_id": loan, "category_id": null, "charges_gmf": false, "subscription": false,
        "automatic": true, "recurrence": { "start": "2027-03-20", "unit": "month", "every": 1, "month_end": false, "until": null } })).await;
    let c = calendar(&p).await;
    assert_eq!(c["items"].as_array().unwrap().len(), 1);
    assert_eq!(
        (c["items"][0]["flow"].as_str(), c["totals"][0]["to_pay"].as_i64()),
        (Some("pay"), Some(100_000_00))
    );

    // Recorded on its own, it only lacks its interest.
    p.go_to("2027-03-21").await;
    keel_infrastructure::schedules::occurrences::catch_up(&p.state).await.unwrap();
    let l = p.ok("GET", "/api/loans", Value::Null).await[0].clone();
    assert_eq!((l["owed"].as_i64(), l["untouched"].as_bool()), (Some(500_000_00), Some(false)));
    let tx = text(&l["movements"][0]["transaction_id"]);
    let path = format!("/api/loans/{loan}/payments/{tx}/interest");
    let l = p.ok("PUT", &path, json!({ "interest": 9_000_00, "interest_id": id() })).await;
    assert_eq!(l["owed"], 509_000_00);
    assert_eq!(month(&p).await, (0, 9_000_00));
}

#[tokio::test]
async fn an_emergency_fund_goes_by_stages() {
    let p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 9_000_000_00).await;
    let id = id();
    let fund = json!({ "id": id, "currency": "COP", "name": "Rainy day", "kind": "emergency",
        "target": 6_000_000_00, "months": 6, "deadline": null, "milestones": [3, 1, 3] });
    let g = p.ok("POST", "/api/goals", fund.clone()).await;
    let stage = |months: i64, amount: i64, reached: bool| json!({ "months": months, "amount": amount, "reached": reached });
    let stages = json!([stage(1, 1_000_000_00, false), stage(3, 3_000_000_00, false)]);
    assert_eq!(g["milestones"], stages);
    let (_, g) = share(&p, &id, json!([amount(&bank, 3_000_000_00)])).await;
    let stages = json!([stage(1, 1_000_000_00, true), stage(3, 3_000_000_00, true)]);
    assert_eq!((&g["milestones"], g["missing"].as_i64()), (&stages, Some(3_000_000_00)));

    let path = format!("/api/goals/{id}");
    let edit = |g: &Value, change: Value| {
        with(with(fund.clone(), json!({ "version": g["version"], "milestones": null })), change)
    };
    // An app that does not know about them does not remove them, and they follow the target.
    let g = p.ok("PUT", &path, edit(&g, json!({ "target": 12_000_000_00_i64 }))).await;
    let stages = json!([stage(1, 2_000_000_00, true), stage(3, 6_000_000_00, false)]);
    assert_eq!(g["milestones"], stages);
    // One that is no longer before the target leaves.
    let g = p.ok("PUT", &path, edit(&g, json!({ "months": 3, "target": 6_000_000_00 }))).await;
    assert_eq!(g["milestones"], json!([stage(1, 2_000_000_00, true)]));
    for wrong in [json!([3]), json!([0]), json!([-1]), json!((1..=13).collect::<Vec<_>>())] {
        let body = edit(&g, json!({ "months": 3, "milestones": wrong }));
        let (s, v) = p.request("PUT", &path, body).await;
        assert_eq!((s, code(&v)), (StatusCode::UNPROCESSABLE_ENTITY, "invalid_goal"));
    }
    // As a plain goal they are amounts: the months do not become cents.
    let plain = json!({ "kind": "saving", "months": null, "target": 6_000_000_00 });
    let g = p.ok("PUT", &path, edit(&g, plain.clone())).await;
    assert_eq!(g["milestones"], json!([]));
    let g =
        p.ok("PUT", &path, edit(&g, with(plain, json!({ "milestones": [4_000_000_00] })))).await;
    assert_eq!(
        g["milestones"],
        json!([{ "months": null, "amount": 4_000_000_00, "reached": false }])
    );
    p.ok("DELETE", &format!("{path}?version={}", g["version"]), Value::Null).await;
}

#[tokio::test]
async fn a_loan_says_how_many_installments_are_left() {
    let p = TestApp::logged_in().await;
    let bank = p.account("Bank", "COP", 5_000_000_00).await;
    let l = p
        .ok("POST", "/api/loans", new_loan("Credit", "borrowed", 1_000_000_00, money(&bank)))
        .await;
    let term = |l: &Value| {
        let x = |k: &str| l[k].as_i64();
        (x("installment"), l["installment_guessed"].as_bool().unwrap(), x("installments_left"))
    };
    assert_eq!(term(&l), (None, false, None));

    // Nobody wrote it: it is the payment that repeats, with the interest it had. At 2 % a month,
    // 12 installments of 94,559.60.
    let path = format!("/api/loans/{}", text(&l["id"]));
    let pay = |amount: i64, interest: i64| payment(money(&bank), amount, interest);
    let payments = format!("{path}/payments");
    let l = p.ok("POST", &payments, pay(94_559_60, 20_000_00)).await;
    assert_eq!(term(&l), (Some(94_559_60), true, Some(11)));
    let l = p.ok("POST", &payments, pay(94_559_60, 18_508_81)).await;
    assert_eq!(term(&l), (Some(94_559_60), true, Some(10)));
    // An extra payment shortens it, and is not the installment.
    let l = p.ok("POST", &payments, pay(400_000_00, 0)).await;
    assert_eq!(term(&l), (Some(94_559_60), true, Some(6)));

    // What is written rules, and an app that does not know about it does not remove it.
    let edit = |l: &Value, change: Value| {
        let d = json!({ "version": l["version"], "name": "Credit", "annual": null, "due": null, "archived": false });
        with(d, change)
    };
    let l = p.ok("PUT", &path, edit(&l, json!({ "installment": 50_000_00 }))).await;
    assert_eq!(
        (l["installment"].as_i64(), l["installment_guessed"].as_bool()),
        (Some(50_000_00), Some(false))
    );
    let l = p.ok("PUT", &path, edit(&l, json!({}))).await;
    assert_eq!(l["installment"], 50_000_00);
    let l = p.ok("PUT", &path, edit(&l, json!({ "installment": 1_00 }))).await;
    assert_eq!(l["installments_left"], Value::Null, "it does not cover the interest");
    let (s, v) = p.request("PUT", &path, edit(&l, json!({ "installment": -1 }))).await;
    assert_eq!((s, code(&v)), (StatusCode::UNPROCESSABLE_ENTITY, "amount_not_positive"));
    let l = p.ok("PUT", &path, edit(&l, json!({ "installment": 0 }))).await;
    assert_eq!(term(&l), (Some(94_559_60), true, Some(6)));
}
