//! Where the assistant may send its requests, besides the known providers.

use crate::Hub;
use crate::db::Db;
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::http::JsonBody;
use crate::session::Admin;
use axum::{Json, extract::State};
use keel_application::assistant::services::{MAX_SERVICES, check_service, is_local};
use keel_application::assistant::settings::LocalServices;
use std::collections::BTreeSet;
use std::sync::{Arc, PoisonError, RwLock};

#[derive(Clone, Default)]
pub struct Services {
    /// From KEEL_PROVIDERS.
    fixed: Arc<[String]>,
    /// Those of the settings, as they are in the database.
    added: Arc<RwLock<Vec<String>>>,
}

impl Services {
    pub async fn load(system: &Db, fixed: &[String]) -> ApiResult<Self> {
        let added = system
            .read(|c| {
                let mut s = c.prepare("SELECT url FROM local_services ORDER BY url")?;
                let urls = s.query_map([], |f| f.get(0))?.collect::<Result<_, _>>()?;
                Ok(urls)
            })
            .await?;
        Ok(Self { fixed: fixed.into(), added: Arc::new(RwLock::new(added)) })
    }

    fn added(&self) -> Vec<String> {
        self.added.read().unwrap_or_else(PoisonError::into_inner).clone()
    }

    pub fn all(&self) -> Vec<String> {
        self.fixed.iter().cloned().chain(self.added()).collect()
    }

    pub fn local(&self) -> Vec<String> {
        self.all().into_iter().filter(|url| is_local(url)).collect()
    }
}

pub async fn list_services(State(h): State<Hub>, _: Admin) -> Json<LocalServices> {
    Json(LocalServices { urls: h.services.added() })
}

/// Those that are not in the list stop being used at once.
pub async fn save_services(
    State(h): State<Hub>,
    _: Admin,
    JsonBody(d): JsonBody<LocalServices>,
) -> ApiResult<Json<LocalServices>> {
    let urls = d.urls.iter().map(|u| check_service(u)).collect::<Result<BTreeSet<_>, _>>()?;
    if urls.len() > MAX_SERVICES {
        return Err(ApiError::Invalid(ErrorCode::InvalidData));
    }
    let urls: Vec<String> = urls.into_iter().collect();
    let kept = urls.clone();
    h.system
        .write(move |c| {
            c.execute("DELETE FROM local_services", [])?;
            let mut s = c.prepare("INSERT INTO local_services (url) VALUES (?1)")?;
            for url in &kept {
                s.execute([url])?;
            }
            Ok(())
        })
        .await?;
    h.services.added.write().unwrap_or_else(PoisonError::into_inner).clone_from(&urls);
    Ok(Json(LocalServices { urls }))
}
