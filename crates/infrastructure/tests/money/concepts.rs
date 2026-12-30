//! What the user explained about the notifications of the banks. All data is made up.

#![allow(clippy::unwrap_used, clippy::inconsistent_digit_grouping)]

use crate::common;

use axum::http::StatusCode;
use common::*;
use serde_json::{Value, json};

fn concept(place: &str, description: &str, category: Option<&str>) -> Value {
    json!({ "place": place, "kind": "expense", "description": description, "category_id": category, "automatic": true })
}

fn change(concepts: Value, forgotten: Value, products: Value) -> Value {
    json!({ "concepts": concepts, "forgotten": forgotten, "products": products })
}

#[tokio::test]
async fn remembers_what_each_place_means_and_forgets_it() {
    let p = TestApp::logged_in().await;
    let empty = json!({ "concepts": [], "products": [] });
    assert_eq!(p.ok("GET", "/api/concepts", Value::Null).await, empty);

    let card = p.account("Made-up card", "COP", 0).await;
    let games = concept("MADE UP STORE", "Games", Some("juegos"));
    let product = json!({ "name": "RappiCard", "account_id": card });
    let first = change(json!([games]), json!([]), json!([product]));
    let known = json!({ "concepts": [games], "products": [product] });
    // The same change may arrive twice.
    assert_eq!(p.ok("PUT", "/api/concepts", first.clone()).await, known);
    assert_eq!(p.ok("PUT", "/api/concepts", first).await, known);
    assert_eq!(p.ok("GET", "/api/concepts", Value::Null).await, known);

    // Written in another way it is the same place, and the last explanation stays.
    let again = change(json!([concept("Made Up Store", "Console", None)]), json!([]), json!([]));
    let v = p.ok("PUT", "/api/concepts", again).await;
    assert_eq!(v["concepts"].as_array().unwrap().len(), 1);
    assert_eq!(v["concepts"][0]["description"], "Console");
    assert_eq!(v["concepts"][0]["category_id"], Value::Null);

    // Of the other kind there is nothing to forget.
    for (kind, left) in [("income", 1), ("expense", 0)] {
        let forgotten = json!([{ "place": "made up store", "kind": kind }]);
        let v = p.ok("PUT", "/api/concepts", change(json!([]), forgotten, json!([]))).await;
        assert_eq!(v["concepts"].as_array().unwrap().len(), left);
    }
}

#[tokio::test]
async fn keeps_the_rest_when_a_category_or_an_account_is_gone() {
    let p = TestApp::logged_in().await;
    let gone = json!([{ "name": "RappiPay", "account_id": "gone" }]);
    let v = p
        .ok(
            "PUT",
            "/api/concepts",
            change(json!([concept("CAFE LUNA", "Coffee", Some("gone"))]), json!([]), gone),
        )
        .await;
    assert_eq!(v["concepts"][0]["description"], "Coffee");
    assert_eq!(v["concepts"][0]["category_id"], Value::Null);
    assert_eq!(v["products"], json!([]));
    // A category of income does not explain an expense.
    let wrong =
        change(json!([concept("CAFE LUNA", "Coffee", Some("ingresos"))]), json!([]), json!([]));
    let v = p.ok("PUT", "/api/concepts", wrong).await;
    assert_eq!(v["concepts"][0]["category_id"], Value::Null);
}

#[tokio::test]
async fn rejects_what_cannot_be_a_place() {
    let p = TestApp::logged_in().await;
    let long = "x".repeat(201);
    let transfer = json!({ "place": "CAFE LUNA", "kind": "transfer", "description": "", "category_id": null, "automatic": true });
    for bad in [
        concept(" ", "Coffee", None),
        concept(&long, "Coffee", None),
        concept("CAFE LUNA", &long, None),
        transfer,
    ] {
        let (status, _) =
            p.request("PUT", "/api/concepts", change(json!([bad]), json!([]), json!([]))).await;
        assert_eq!(status, StatusCode::UNPROCESSABLE_ENTITY);
    }
    assert_eq!(p.ok("GET", "/api/concepts", Value::Null).await["concepts"], json!([]));
}
