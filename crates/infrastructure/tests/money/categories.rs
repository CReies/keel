//! Moving categories and bringing them from another application. All data is made up.

#![allow(clippy::unwrap_used, clippy::inconsistent_digit_grouping)]

use crate::common;

use axum::http::StatusCode;
use common::*;
use serde_json::{Value, json};

async fn all(p: &TestApp) -> Vec<Value> {
    p.ok("GET", "/api/categories", Value::Null).await.as_array().unwrap().clone()
}

async fn find(p: &TestApp, name: &str, parent: Option<&str>) -> Value {
    let parent = json!(parent);
    all(p).await.into_iter().find(|c| c["name"] == name && c["parent_id"] == parent).unwrap()
}

async fn relocate(p: &TestApp, id: &str, name: &str, parent: Option<&str>) -> (StatusCode, Value) {
    let d = json!({ "name": name, "archived": false, "place": { "parent_id": parent } });
    p.request("PUT", &format!("/api/categories/{id}"), d).await
}

async fn spend(p: &TestApp, account: &str, category: &str, amount: i64, date: &str) {
    let t = with(tx("expense", account, amount, date), json!({ "category_id": category }));
    p.ok("POST", "/api/transactions", t).await;
}

async fn count(p: &TestApp, filter: &str) -> usize {
    let v = p.ok("GET", &format!("/api/transactions?{filter}"), Value::Null).await;
    v["transactions"].as_array().unwrap().len()
}

#[tokio::test]
async fn moving_a_category_changes_no_transaction_nor_balance() {
    let p = TestApp::logged_in().await;
    let bank = p.account("North Bank", "COP", 1_000_000_00).await;
    spend(&p, &bank, "juegos", 30_000_00, "2027-03-02").await;
    spend(&p, &bank, "viajes", 50_000_00, "2027-03-03").await;
    spend(&p, &bank, "ocio", 5_000_00, "2027-02-03").await;
    let list = async || p.ok("GET", "/api/transactions", Value::Null).await;
    let month = async || p.ok("GET", "/api/summary", Value::Null).await;
    let before = (list().await, p.balance(&bank).await, month().await);
    assert_eq!(count(&p, "category_id=ocio").await, 3);

    assert_eq!(relocate(&p, "juegos", "Juegos", None).await.0, StatusCode::OK);
    assert_eq!((list().await, p.balance(&bank).await, month().await), before);
    // The filter follows it.
    assert_eq!(count(&p, "category_id=ocio").await, 2);
    assert_eq!(count(&p, "category_id=juegos").await, 1);

    // Now it admits subcategories, and what was directly in it can be told apart.
    let new = json!({ "name": "Arcade", "kind": "expense", "parent_id": "juegos" });
    let arcade = p.ok("POST", "/api/categories", new).await["id"].as_str().unwrap().to_owned();
    spend(&p, &bank, &arcade, 1_000_00, "2027-03-04").await;
    assert_eq!(count(&p, "category_id=juegos").await, 2);
    assert_eq!(count(&p, "category_id=juegos&direct=true").await, 1);
    assert_eq!(count(&p, "category_id=juegos&direct=false").await, 2);

    // With subcategories it cannot go back inside another one.
    let (s, v) = relocate(&p, "juegos", "Juegos", Some("ocio")).await;
    assert_eq!(
        (s, &v["code"]),
        (StatusCode::UNPROCESSABLE_ENTITY, &json!("category_has_children"))
    );
    assert_eq!(relocate(&p, &arcade, "Arcade", None).await.0, StatusCode::OK);
    assert_eq!(relocate(&p, "juegos", "Juegos", Some("ocio")).await.0, StatusCode::OK);
    assert_eq!(count(&p, "category_id=ocio").await, 3);
}

#[tokio::test]
async fn a_category_only_moves_where_it_fits() {
    let p = TestApp::logged_in().await;
    let code = async |id: &str, name: &str, parent: Option<&str>| {
        relocate(&p, id, name, parent).await.1["code"].clone()
    };
    assert_eq!(code("gmf", "4x1000", None).await, "system_category");
    assert_eq!(code("juegos", "Juegos", Some("mercado")).await, "invalid_parent_category");
    assert_eq!(code("juegos", "Juegos", Some("ingresos")).await, "invalid_parent_category");
    assert_eq!(code("juegos", "Juegos", Some("juegos")).await, "category_has_children");
    assert_eq!(code("juegos", "Juegos", Some("nothing")).await, "category_not_found");
    let new = json!({ "name": "juegos", "kind": "expense", "parent_id": null });
    p.ok("POST", "/api/categories", new).await;
    assert_eq!(code("juegos", "Juegos", None).await, "category_name_taken");
    // Nothing of a rejected change is saved, not even the name.
    assert_eq!(code("juegos", "Other name", Some("mercado")).await, "invalid_parent_category");
    assert_eq!(find(&p, "Juegos", Some("ocio")).await["id"], "juegos");
    // An edit that says nothing about its place leaves it there.
    let d = json!({ "name": "Videogames", "archived": false });
    assert_eq!(p.ok("PUT", "/api/categories/juegos", d).await["parent_id"], "ocio");
}

#[tokio::test]
async fn a_move_respects_the_budgets() {
    let mut p = TestApp::logged_in().await;
    let budget = async |p: &TestApp, category: &str, from: &str, amount: i64| {
        let b =
            json!({ "category_id": category, "currency": "COP", "from": from, "amount": amount });
        p.ok("PUT", "/api/budgets", b).await
    };
    budget(&p, "bienestar", "2027-03-01", 100_00).await;
    budget(&p, "juegos", "2027-03-01", 200_00).await;
    let v = relocate(&p, "juegos", "Juegos", Some("bienestar")).await.1;
    assert_eq!(v["code"], "budget_exceeds_parent");
    budget(&p, "juegos", "2027-03-01", 80_00).await;
    assert_eq!(relocate(&p, "juegos", "Juegos", Some("bienestar")).await.0, StatusCode::OK);
    let v = p.ok("GET", "/api/budgets", Value::Null).await;
    // It is now part of the one of its parent.
    assert_eq!(v["currencies"][0]["limit"], 100_00);
    assert_eq!(relocate(&p, "juegos", "Juegos", Some("ocio")).await.0, StatusCode::OK);

    // What did not fit in a month that ended does not stop it.
    budget(&p, "juegos", "2027-03-01", 200_00).await;
    p.go_to("2027-05-10").await;
    let v = relocate(&p, "juegos", "Juegos", Some("bienestar")).await.1;
    assert_eq!(v["code"], "budget_exceeds_parent");
    budget(&p, "juegos", "2027-05-01", 50_00).await;
    assert_eq!(relocate(&p, "juegos", "Juegos", Some("bienestar")).await.0, StatusCode::OK);
}

const FILE: &str = "\u{feff}account,amount,income,type,category name,subcategory name\n\
    Bank,-10,false,,Juegos,Arcade\n\
    Bank,-10,false,,Juegos,\"Cards, dice\"\n\
    Bank,-10,false,,Juegos,arcade\n\
    Bank,5,true,,Juegos,Arcade\n\
    Bank,-1,false,,Salud,\n\
    Bank,-1,false,,Garden,\n\
    Bank,9,true,,Bonus,Yearly\n\
    Bank,-1,false,,,\n";

#[tokio::test]
async fn brings_the_categories_of_cashew_once() {
    let p = TestApp::logged_in().await;
    let bank = p.account("North Bank", "COP", 100_00).await;
    spend(&p, &bank, "juegos", 30_00, "2027-03-02").await;
    let preview =
        async || p.ok("POST", "/api/imports/categories/preview", json!({ "text": FILE })).await;
    let child = |name: &str, exists: bool| json!({ "name": name, "exists": exists });
    let v = preview().await;
    assert_eq!(
        v,
        json!([
            { "name": "Bonus", "kind": "income", "exists": false, "inside": null, "children": [child("Yearly", false)] },
            { "name": "Garden", "kind": "expense", "exists": false, "inside": null, "children": [] },
            { "name": "Juegos", "kind": "expense", "exists": true, "inside": "Ocio y desarrollo",
              "children": [child("Arcade", false), child("Cards, dice", false)] },
            { "name": "Salud", "kind": "expense", "exists": true, "inside": "Bienestar", "children": [] },
        ])
    );
    let count = all(&p).await.len();
    let chosen = json!([
        { "name": "Juegos", "kind": "expense", "children": ["Arcade", "Cards, dice"] },
        { "name": "Garden", "kind": "expense", "children": [] },
    ]);
    let v = p.ok("POST", "/api/imports/categories", chosen.clone()).await;
    assert_eq!(v, json!({ "created": 3, "moved": ["Juegos"] }));
    // The same one, now a main category, with its transaction.
    assert_eq!(find(&p, "Juegos", None).await["id"], "juegos");
    find(&p, "Arcade", Some("juegos")).await;
    assert_eq!(p.balance(&bank).await, 70_00);
    assert_eq!(all(&p).await.len(), count + 3);

    let v = p.ok("POST", "/api/imports/categories", chosen).await;
    assert_eq!(v, json!({ "created": 0, "moved": [] }));
    assert_eq!(all(&p).await.len(), count + 3);
    assert_eq!(preview().await[2]["children"][0], child("Arcade", true));

    let other = json!({ "text": "date,amount\n2027-01-01,5\n" });
    let (_, v) = p.request("POST", "/api/imports/categories/preview", other).await;
    assert_eq!(v["code"], "csv_columns_not_found");
}
