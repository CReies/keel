//! What is attached to a transaction. All data is made up.

#![allow(clippy::unwrap_used, clippy::inconsistent_digit_grouping)]

use crate::common;

use axum::http::{HeaderMap, StatusCode, header};
use common::*;
use http_body_util::BodyExt;
use keel_infrastructure::files::MAX_FILE;
use serde_json::{Value, json};
use tower::ServiceExt;
use uuid::Uuid;

const PDF: &[u8] = b"%PDF-1.7 a made-up invoice";

fn id() -> String {
    Uuid::now_v7().to_string()
}

async fn attach(
    p: &TestApp,
    transaction: &str,
    file: &str,
    name: &str,
    bytes: &[u8],
) -> (StatusCode, Value) {
    let path = format!("/api/transactions/{transaction}/files");
    let r = p.app.clone().oneshot(attachment(&path, &p.cookie, file, name, bytes)).await.unwrap();
    let status = r.status();
    let bytes = r.into_body().collect().await.unwrap().to_bytes();
    (status, serde_json::from_slice(&bytes).unwrap_or(Value::Null))
}

async fn download(p: &TestApp, file: &str) -> (StatusCode, HeaderMap, Vec<u8>) {
    let s = http_request("GET", &format!("/api/files/{file}"), &p.cookie, &Value::Null);
    let r = p.app.clone().oneshot(s).await.unwrap();
    let (status, headers) = (r.status(), r.headers().clone());
    (status, headers, r.into_body().collect().await.unwrap().to_bytes().to_vec())
}

async fn kept(p: &TestApp) -> i64 {
    let read =
        |c: &rusqlite::Connection| Ok(c.query_row("SELECT count(*) FROM files", [], |f| f.get(0))?);
    p.db.read(read).await.unwrap()
}

async fn expense(p: &TestApp) -> String {
    let account = p.account(&id(), "COP", 100_000_00).await;
    let new = tx("expense", &account, 5_000_00, "2027-03-02");
    p.ok("POST", "/api/transactions", new.clone()).await;
    new["id"].as_str().unwrap().to_owned()
}

#[tokio::test]
async fn a_file_stays_with_its_transaction_until_it_is_taken_away() {
    let p = TestApp::logged_in().await;
    let t = expense(&p).await;
    let (invoice, page) = (id(), id());
    let (status, v) = attach(&p, &t, &invoice, "Factura ñ.pdf", PDF).await;
    assert_eq!(status, StatusCode::OK, "{v}");
    // Sending it again, as a device does when it does not know if it arrived, does not repeat it.
    let (_, v) = attach(&p, &t, &invoice, "Factura ñ.pdf", PDF).await;
    let expected = json!([{ "id": invoice, "name": "Factura ñ.pdf", "mime": "application/pdf",
        "size": PDF.len() }]);
    assert_eq!((&v["files"], &v["version"]), (&expected, &json!(1)));

    let (_, headers, bytes) = download(&p, &invoice).await;
    assert_eq!(bytes, PDF);
    assert_eq!(headers[header::CONTENT_TYPE], "application/pdf");
    assert_eq!(
        headers[header::CONTENT_DISPOSITION],
        "inline; filename*=UTF-8''Factura%20%C3%B1.pdf"
    );
    assert_eq!(headers[header::CACHE_CONTROL], "no-store");

    // A page is never opened inside Keel, whatever the device says it is.
    attach(&p, &t, &page, "../a.html", b"<script>alert(1)</script>").await;
    let (_, headers, _) = download(&p, &page).await;
    assert_eq!(headers[header::CONTENT_TYPE], "application/octet-stream");
    assert_eq!(headers[header::CONTENT_DISPOSITION], "attachment; filename*=UTF-8''a.html");
    assert_eq!(headers[header::X_CONTENT_TYPE_OPTIONS], "nosniff");

    // Editing the transaction does not lose them, nor deleting it and taking it back.
    let list = p.ok("GET", "/api/transactions", Value::Null).await;
    let listed = list["transactions"].as_array().unwrap().iter().find(|x| x["id"] == *t).unwrap();
    assert_eq!(listed["files"].as_array().unwrap().len(), 2);
    let path = format!("/api/transactions/{t}/files/{page}");
    let v = p.ok("DELETE", &path, Value::Null).await;
    assert_eq!(v["files"], expected);
    p.ok("DELETE", &path, Value::Null).await;
    assert_eq!(download(&p, &page).await.0, StatusCode::NOT_FOUND);
    assert_eq!(kept(&p).await, 1);

    p.ok("POST", "/api/start-over", Value::Null).await;
    assert_eq!(kept(&p).await, 0);
}

#[tokio::test]
async fn what_does_not_fit_is_explained() {
    let p = TestApp::logged_in().await;
    let t = expense(&p).await;
    let (status, v) = attach(&p, &id(), &id(), "a.pdf", PDF).await;
    assert_eq!((status, &v["code"]), (StatusCode::NOT_FOUND, &json!("transaction_not_found")));
    let (_, v) = attach(&p, &t, &id(), "a.pdf", b"").await;
    assert_eq!(v["code"], "missing_file");
    let (_, v) = attach(&p, &t, "../x", "a.pdf", PDF).await;
    assert_eq!(v["code"], "invalid_id");
    let (_, v) = attach(&p, &t, &id(), "a.bin", &vec![1; MAX_FILE + 1]).await;
    assert_eq!(v["code"], "file_too_large");

    let first = id();
    attach(&p, &t, &first, "0.pdf", PDF).await;
    // The same identifier does not take the file of another transaction.
    let (_, v) = attach(&p, &expense(&p).await, &first, "0.pdf", PDF).await;
    assert_eq!(v["code"], "invalid_id");
    for n in 1..10 {
        assert_eq!(attach(&p, &t, &id(), &format!("{n}.pdf"), PDF).await.0, StatusCode::OK);
    }
    let (_, v) = attach(&p, &t, &id(), "10.pdf", PDF).await;
    assert_eq!(v["code"], "too_many_files");
    assert_eq!(kept(&p).await, 10);
}
