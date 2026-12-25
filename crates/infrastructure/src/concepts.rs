//! What the user explained about the notifications of the banks. The app reads them on the phone:
//! here is only what each place means, so that it outlives the phone.

use crate::AppState;
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::sqlite::Sqlite;
use crate::web::JsonBody;
use axum::Json;
use keel_application::categories;
use keel_application::error::AppError;
use keel_domain::transactions::TransactionKind;
use rusqlite::{Connection, params};
use serde::{Deserialize, Serialize};

const MAX_NAME: usize = 200;
const MAX_CHANGES: usize = 1000;

#[derive(Debug, Serialize, Deserialize)]
pub struct Concept {
    /// As the bank writes it. Uppercase and lowercase are the same.
    place: String,
    kind: TransactionKind,
    description: String,
    category_id: Option<String>,
    /// The next ones are recorded without asking.
    automatic: bool,
}

#[derive(Debug, Serialize, Deserialize)]
pub struct Product {
    name: String,
    account_id: String,
}

#[derive(Debug, Serialize)]
pub struct Memory {
    concepts: Vec<Concept>,
    products: Vec<Product>,
}

#[derive(Debug, Deserialize)]
pub struct ConceptRef {
    place: String,
    kind: TransactionKind,
}

/// What changed on the phone, perhaps without a connection. Sending it again changes nothing else.
#[derive(Debug, Deserialize)]
pub struct MemoryChange {
    concepts: Vec<Concept>,
    forgotten: Vec<ConceptRef>,
    products: Vec<Product>,
}

fn read(c: &Connection) -> ApiResult<Memory> {
    let concepts = c
        .prepare_cached(
            "SELECT place, kind, description, category_id, automatic FROM concepts ORDER BY place, kind",
        )?
        .query_map([], |f| {
            Ok(Concept {
                place: f.get(0)?,
                kind: TransactionKind::from_code(f.get_ref(1)?.as_str()?)
                    .ok_or(rusqlite::Error::InvalidQuery)?,
                description: f.get(2)?,
                category_id: f.get(3)?,
                automatic: f.get(4)?,
            })
        })?
        .collect::<Result<_, _>>()?;
    let products = c
        .prepare_cached("SELECT name, account_id FROM bank_products ORDER BY name")?
        .query_map([], |f| Ok(Product { name: f.get(0)?, account_id: f.get(1)? }))?
        .collect::<Result<_, _>>()?;
    Ok(Memory { concepts, products })
}

fn check(name: &str) -> ApiResult<&str> {
    let name = name.trim();
    if name.is_empty() || name.chars().count() > MAX_NAME {
        return Err(ApiError::Invalid(ErrorCode::InvalidData));
    }
    Ok(name)
}

fn change(c: &Connection, m: &MemoryChange) -> ApiResult<()> {
    if m.concepts.len() + m.forgotten.len() + m.products.len() > MAX_CHANGES {
        return Err(ApiError::Invalid(ErrorCode::InvalidData));
    }
    for f in &m.forgotten {
        c.prepare_cached("DELETE FROM concepts WHERE place = ?1 AND kind = ?2")?
            .execute([f.place.trim(), f.kind.code()])?;
    }
    for k in &m.concepts {
        let known = matches!(k.kind, TransactionKind::Income | TransactionKind::Expense);
        if !known || k.description.chars().count() > MAX_NAME {
            return Err(ApiError::Invalid(ErrorCode::InvalidData));
        }
        // It may have changed while the phone had no connection: the rest is still worth keeping.
        let category = match &k.category_id {
            Some(id) => match categories::validate(&Sqlite(c), id, k.kind) {
                Ok(()) => Some(id),
                Err(e @ AppError::Internal(_)) => return Err(e.into()),
                Err(_) => None,
            },
            None => None,
        };
        c.prepare_cached(
            "INSERT INTO concepts (place, kind, description, category_id, automatic)
             VALUES (?1, ?2, ?3, ?4, ?5)
             ON CONFLICT DO UPDATE SET description = excluded.description,
               category_id = excluded.category_id, automatic = excluded.automatic",
        )?
        .execute(params![
            check(&k.place)?,
            k.kind.code(),
            k.description.trim(),
            category,
            k.automatic
        ])?;
    }
    for p in &m.products {
        c.prepare_cached(
            "INSERT INTO bank_products (name, account_id)
             SELECT ?1, id FROM accounts WHERE id = ?2
             ON CONFLICT DO UPDATE SET account_id = excluded.account_id",
        )?
        .execute([check(&p.name)?, &p.account_id])?;
    }
    Ok(())
}

pub async fn show(e: AppState) -> ApiResult<Json<Memory>> {
    e.db.read(|c| Ok(Json(read(c)?))).await
}

/// Keeps what the phone learned and answers everything that is known.
pub async fn learn(e: AppState, JsonBody(m): JsonBody<MemoryChange>) -> ApiResult<Json<Memory>> {
    e.db.write(move |c| {
        change(c, &m)?;
        Ok(Json(read(c)?))
    })
    .await
}
