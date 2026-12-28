//! A made-up bank. Its statements say in JSON what its plugin has to answer.

#![allow(clippy::inconsistent_digit_grouping)]

use super::{TestApp, http_request};
use axum::{body::Body, http::StatusCode};
use http_body_util::BodyExt;
use serde_json::{Value, json};
use std::io::{Cursor, Write};
use tower::ServiceExt;

pub const MANIFEST: &str = include_str!("../plugin/plugin.json");
pub const CODE: &[u8] = include_bytes!("../plugin/plugin.wasm");

/// A `.keel` file.
pub fn pack(manifest: &str, code: &[u8]) -> Vec<u8> {
    zipped(&[("plugin.json", manifest.as_bytes()), ("plugin.wasm", code)])
}

pub fn zipped(files: &[(&str, &[u8])]) -> Vec<u8> {
    let mut z = zip::ZipWriter::new(Cursor::new(vec![]));
    let options = zip::write::SimpleFileOptions::default();
    for (name, content) in files {
        z.start_file(*name, options).unwrap();
        z.write_all(content).unwrap();
    }
    z.finish().unwrap().into_inner()
}

/// The plugin of the made-up bank, with changes in its card.
pub fn demo(fields: Value) -> Vec<u8> {
    let manifest = super::with(serde_json::from_str(MANIFEST).unwrap(), fields);
    pack(&manifest.to_string(), CODE)
}

impl TestApp {
    /// With the bank already installed.
    pub async fn with_bank() -> Self {
        let p = Self::logged_in().await;
        let (status, v) = p.upload("/api/plugins/file", demo(json!({}))).await;
        assert_eq!(status, StatusCode::OK, "{v}");
        p
    }

    pub async fn upload(&self, path: &str, file: Vec<u8>) -> (StatusCode, Value) {
        let mut request = http_request("POST", path, &self.cookie, &Value::Null);
        *request.body_mut() = Body::from(file);
        let r = self.app.clone().oneshot(request).await.unwrap();
        let status = r.status();
        let bytes = r.into_body().collect().await.unwrap().to_bytes();
        (status, serde_json::from_slice(&bytes).unwrap_or(Value::Null))
    }
}

/// The file as the web sends it, after reading the text of the PDF.
pub fn file(name: &str, statement: &Value) -> Value {
    let text = format!("DEMO BANK\n{statement:#}");
    json!({ "file": name, "lines": text.lines().collect::<Vec<_>>() })
}

pub fn row(date: &str, description: &str, amount: i64) -> Value {
    json!({ "date": date, "description": description, "amount": amount })
}

/// `installments` is the one charged and how many there are.
fn line(
    row: Value,
    nature: &str,
    money: (i64, i64),
    installments: (u32, u32),
    rate: Value,
) -> Value {
    super::with(
        row,
        json!({ "nature": nature, "is_new": installments.0 == 1, "billed": money.0,
            "remaining": money.1, "installment": installments.0, "installments": installments.1,
            "monthly_rate": rate }),
    )
}

/// Two statements in a row: the purchase in installments appears in both.
pub fn january() -> Value {
    json!({ "product": "demo_card", "from": "2026-12-31", "to": "2027-01-30", "opening_balance": 0,
        "card": { "due": "2027-02-10", "minimum": 80_600_00, "total": 140_600_00,
            "interest": 600_00, "credit_limit": 3_000_000_00, "last4": "2222", "lines": [
                line(row("2027-01-19", "FURNITURE", -90_000_00), "purchase", (30_000_00, 60_000_00), (1, 3), json!("1.6667")),
                line(row("2027-01-20", "MERCADO", -50_000_00), "purchase", (50_000_00, 0), (1, 1), json!("0")),
                line(row("2027-01-30", "Intereses corrientes", -600_00), "interest", (600_00, 0), (1, 1), Value::Null),
            ] } })
}

pub fn february() -> Value {
    json!({ "product": "demo_card", "from": "2027-01-31", "to": "2027-02-27",
        "opening_balance": -140_600_00,
        "card": { "due": "2027-03-10", "minimum": 50_900_00, "total": 80_900_00,
            "interest": 900_00, "credit_limit": 3_000_000_00, "last4": "2222", "lines": [
                line(row("2027-01-19", "FURNITURE", -90_000_00), "purchase", (30_000_00, 30_000_00), (2, 3), json!("1.6667")),
                line(row("2027-02-03", "PAGOS POR PSE", 80_600_00), "payment", (0, 0), (1, 1), json!("0")),
                line(row("2027-02-10", "DEVOLUCION", 5_000_00), "refund", (0, 0), (1, 1), json!("0")),
                line(row("2027-02-12", "CAFE", -25_000_00), "purchase", (20_000_00, 0), (1, 1), json!("0")),
                line(row("2027-02-27", "Intereses corrientes", -900_00), "interest", (900_00, 0), (1, 1), Value::Null),
            ] } })
}
