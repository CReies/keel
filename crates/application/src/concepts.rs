//! What the user explained about the notifications of the banks. The app reads them on the phone:
//! here is only what each place means, so that it outlives the phone.

use crate::categories;
use crate::error::{AppError, AppResult, ErrorCode};
use keel_domain::transactions::TransactionKind;
use serde::{Deserialize, Serialize};

const MAX_NAME: usize = 200;
const MAX_CHANGES: usize = 1000;

#[derive(Debug, Serialize, Deserialize)]
pub struct Concept {
    /// As the bank writes it. Uppercase and lowercase are the same.
    pub place: String,
    pub kind: TransactionKind,
    pub description: String,
    pub category_id: Option<String>,
    /// The next ones are recorded without asking.
    pub automatic: bool,
}

#[derive(Debug, Serialize, Deserialize)]
pub struct Product {
    pub name: String,
    pub account_id: String,
}

#[derive(Debug, Serialize)]
pub struct Memory {
    pub concepts: Vec<Concept>,
    pub products: Vec<Product>,
}

#[derive(Debug, Deserialize)]
pub struct ConceptRef {
    pub place: String,
    pub kind: TransactionKind,
}

/// What changed on the phone, perhaps without a connection. Sending it again changes nothing else.
#[derive(Debug, Deserialize)]
pub struct MemoryChange {
    pub concepts: Vec<Concept>,
    pub forgotten: Vec<ConceptRef>,
    pub products: Vec<Product>,
}

pub trait ConceptReads {
    fn memory(&self) -> AppResult<Memory>;
}

pub trait ConceptWrites {
    fn forget(&self, place: &str, kind: TransactionKind) -> AppResult<()>;
    fn remember(&self, place: &str, concept: &Concept, category: Option<&str>) -> AppResult<()>;
    fn match_product(&self, name: &str, account: &str) -> AppResult<()>;
}

fn check(name: &str) -> AppResult<&str> {
    let name = name.trim();
    if name.is_empty() || name.chars().count() > MAX_NAME {
        return Err(AppError::Invalid(ErrorCode::InvalidData));
    }
    Ok(name)
}

pub fn learn(
    s: &(impl ConceptWrites + ConceptReads + categories::CategoryReads + ?Sized),
    m: &MemoryChange,
) -> AppResult<Memory> {
    if m.concepts.len() + m.forgotten.len() + m.products.len() > MAX_CHANGES {
        return Err(AppError::Invalid(ErrorCode::InvalidData));
    }
    for f in &m.forgotten {
        s.forget(f.place.trim(), f.kind)?;
    }
    for k in &m.concepts {
        let known = matches!(k.kind, TransactionKind::Income | TransactionKind::Expense);
        if !known || k.description.chars().count() > MAX_NAME {
            return Err(AppError::Invalid(ErrorCode::InvalidData));
        }
        // It may have changed while the phone had no connection: the rest is still worth keeping.
        let category = match &k.category_id {
            Some(id) => match categories::validate(s, id, k.kind) {
                Ok(()) => Some(id.as_str()),
                Err(e @ AppError::Internal(_)) => return Err(e),
                Err(_) => None,
            },
            None => None,
        };
        s.remember(check(&k.place)?, k, category)?;
    }
    for p in &m.products {
        s.match_product(check(&p.name)?, &p.account_id)?;
    }
    s.memory()
}
