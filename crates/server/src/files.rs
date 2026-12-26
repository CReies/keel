//! What is kept with a transaction: the photo of the receipt, the invoice or any other document.

use crate::AppState;
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::transactions::{self, Transaction, check_id};
use axum::{
    Json,
    extract::{Multipart, Path},
    http::header,
    response::IntoResponse,
};
use rusqlite::{Connection, OptionalExtension, params};
use serde::Serialize;
use ts_rs::TS;

/// Of each file.
pub const MAX_FILE: usize = 10 * 1024 * 1024;
/// Of the request that brings one, with what goes around it.
pub const MAX_SIZE: usize = MAX_FILE + 1024 * 1024;
const MAX_FILES: usize = 10;
const MAX_NAME: usize = 120;
/// The page of a file can only show the file.
const CSP: &str = "default-src 'none'; img-src 'self'; media-src 'self'; object-src 'self'; \
                   style-src 'unsafe-inline'; base-uri 'none'; frame-ancestors 'none'";
/// What is not shown is only downloaded.
const OTHER: &str = "application/octet-stream";

#[derive(Debug, Clone, PartialEq, Eq, Serialize, TS)]
#[ts(export)]
pub struct FileView {
    pub id: String,
    pub name: String,
    /// By its content. Only images and PDF have their own.
    pub mime: String,
    pub size: i64,
}

/// What a file goes with.
#[derive(Debug, Clone, Copy)]
pub enum Owner {
    Transaction,
    Message,
    Proposal,
}

impl Owner {
    fn table(self) -> (&'static str, &'static str) {
        match self {
            Self::Transaction => ("transaction_files", "transaction_id"),
            Self::Message => ("message_files", "message_id"),
            Self::Proposal => ("proposal_files", "proposal_id"),
        }
    }
}

/// By its first bytes, like the photos of the assistant: what the device says it is does not count.
/// These are the only ones the browser opens inside Keel, and none of them can run anything there.
pub fn mime_of(bytes: &[u8]) -> &'static str {
    match bytes {
        [0xFF, 0xD8, 0xFF, ..] => "image/jpeg",
        [0x89, b'P', b'N', b'G', ..] => "image/png",
        [b'R', b'I', b'F', b'F', _, _, _, _, b'W', b'E', b'B', b'P', ..] => "image/webp",
        [b'%', b'P', b'D', b'F', b'-', ..] => "application/pdf",
        _ => OTHER,
    }
}

/// Saves the content. It has to be linked in the same database transaction.
pub fn keep(c: &Connection, id: &str, name: &str, bytes: &[u8], now: i64) -> ApiResult<()> {
    c.prepare_cached(
        "INSERT INTO files (id, name, mime, size, created_at, content)
         VALUES (?1, ?2, ?3, length(?5), ?4, ?5)",
    )?
    .execute(params![id, name, mime_of(bytes), now, bytes])?;
    Ok(())
}

pub fn link(c: &Connection, owner: Owner, id: &str, file: &str) -> ApiResult<()> {
    let (table, column) = owner.table();
    c.prepare_cached(&format!(
        "INSERT INTO {table} ({column}, file_id) VALUES (?1, ?2) ON CONFLICT DO NOTHING"
    ))?
    .execute([id, file])?;
    Ok(())
}

/// In the order they were added: the identifiers grow with time.
pub fn of(c: &Connection, owner: Owner, id: &str) -> ApiResult<Vec<FileView>> {
    let (table, column) = owner.table();
    let mut s = c.prepare_cached(&format!(
        "SELECT f.id, f.name, f.mime, f.size FROM {table} l JOIN files f ON f.id = l.file_id
         WHERE l.{column} = ?1 ORDER BY f.id"
    ))?;
    let list = s.query_map([id], |f| {
        Ok(FileView { id: f.get(0)?, name: f.get(1)?, mime: f.get(2)?, size: f.get(3)? })
    })?;
    Ok(list.collect::<Result<_, _>>()?)
}

pub fn content(c: &Connection, id: &str) -> ApiResult<Vec<u8>> {
    c.prepare_cached("SELECT content FROM files WHERE id = ?1")?
        .query_row([id], |f| f.get(0))
        .optional()?
        .ok_or(ApiError::NotFound(ErrorCode::FileNotFound))
}

/// Only the name, without folders nor anything that is not seen. The end is kept: it says what it is.
fn clean_name(name: &str) -> String {
    let last = name.rsplit(['/', '\\']).next().unwrap_or_default();
    let name: String = last.chars().filter(|c| !c.is_control()).collect();
    let name = name.trim();
    if name.is_empty() {
        return "archivo".into();
    }
    name.chars().skip(name.chars().count().saturating_sub(MAX_NAME)).collect()
}

/// As it goes in the header of a download, with accents and quotes out of the way.
fn encoded(name: &str) -> String {
    name.bytes()
        .map(|b| {
            if b.is_ascii_alphanumeric() || b"-._".contains(&b) {
                char::from(b).to_string()
            } else {
                format!("%{b:02X}")
            }
        })
        .collect()
}

/// Adds a file to a transaction. Sending it again does not repeat it, and the version of the
/// transaction does not change: nothing that was typed is touched.
pub async fn attach(
    e: AppState,
    Path(id): Path<String>,
    mut form: Multipart,
) -> ApiResult<Json<Transaction>> {
    let id = check_id(&id)?;
    let failed = |_| ApiError::Invalid(ErrorCode::UploadFailed);
    let (mut file, mut name, mut bytes) = (String::new(), String::new(), vec![]);
    while let Some(field) = form.next_field().await.map_err(failed)? {
        match field.name() {
            Some("id") => file = field.text().await.map_err(failed)?,
            Some("file") => {
                name = clean_name(field.file_name().unwrap_or_default());
                bytes = field.bytes().await.map_err(failed)?.to_vec();
            }
            _ => {}
        }
    }
    let file = check_id(&file)?;
    if bytes.is_empty() {
        return Err(ApiError::Invalid(ErrorCode::MissingFile));
    }
    if bytes.len() > MAX_FILE {
        return Err(ApiError::Invalid(ErrorCode::FileTooLarge));
    }
    let now = e.clock.seconds();
    e.db.write(move |c| {
        let saved = transactions::find(c, &id)?;
        if saved.files.iter().any(|f| f.id == file) {
            return Ok(Json(saved));
        }
        if saved.files.len() >= MAX_FILES {
            return Err(ApiError::Invalid(ErrorCode::TooManyFiles));
        }
        if c.prepare_cached("SELECT 1 FROM files WHERE id = ?1")?.exists([&file])? {
            return Err(ApiError::Invalid(ErrorCode::InvalidId));
        }
        keep(c, &file, &name, &bytes, now)?;
        link(c, Owner::Transaction, &id, &file)?;
        Ok(Json(transactions::find(c, &id)?))
    })
    .await
}

/// Takes a file away from a transaction. If nothing else names it, it is deleted.
pub async fn detach(
    e: AppState,
    Path((id, file)): Path<(String, String)>,
) -> ApiResult<Json<Transaction>> {
    let (id, file) = (check_id(&id)?, check_id(&file)?);
    e.db.write(move |c| {
        transactions::find(c, &id)?;
        c.execute(
            "DELETE FROM transaction_files WHERE transaction_id = ?1 AND file_id = ?2",
            [&id, &file],
        )?;
        Ok(Json(transactions::find(c, &id)?))
    })
    .await
}

pub async fn download(e: AppState, Path(id): Path<String>) -> ApiResult<impl IntoResponse> {
    let id = check_id(&id)?;
    let (name, mime, bytes) =
        e.db.read(move |c| {
            c.prepare_cached("SELECT name, mime, content FROM files WHERE id = ?1")?
                .query_row([&id], |f| {
                    Ok((f.get::<_, String>(0)?, f.get::<_, String>(1)?, f.get::<_, Vec<u8>>(2)?))
                })
                .optional()?
                .ok_or(ApiError::NotFound(ErrorCode::FileNotFound))
        })
        .await?;
    let how = if mime == OTHER { "attachment" } else { "inline" };
    let headers = [
        (header::CONTENT_TYPE, mime),
        (header::CONTENT_SECURITY_POLICY, CSP.to_owned()),
        (header::CONTENT_DISPOSITION, format!("{how}; filename*=UTF-8''{}", encoded(&name))),
    ];
    Ok((headers, bytes))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_name_is_only_a_name() {
        assert_eq!(clean_name("C:\\papers\\Factura ñ.pdf"), "Factura ñ.pdf");
        assert_eq!(clean_name("../../etc/pass\nwd"), "passwd");
        assert_eq!(clean_name(" / "), "archivo");
        let long = clean_name(&format!("{}.pdf", "a".repeat(500)));
        assert!(long.chars().count() == MAX_NAME && long.ends_with("a.pdf"));
        assert_eq!(encoded("Año \"1\".pdf"), "A%C3%B1o%20%221%22.pdf");
    }

    #[test]
    fn only_what_cannot_run_is_opened() {
        assert_eq!(mime_of(b"%PDF-1.7"), "application/pdf");
        for other in [&b"<svg onload=x>"[..], b"<html>", b"PK\x03\x04", b""] {
            assert_eq!(mime_of(other), OTHER);
        }
    }
}
