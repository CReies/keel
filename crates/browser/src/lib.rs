//! Keel inside a dedicated worker: it answers what the server would.
#![cfg(target_arch = "wasm32")]

mod files;
mod sharing;
mod vault;

use axum::{
    Extension, Router,
    body::Body,
    http::{Request, header},
};
use files::Files;
use http_body_util::BodyExt;
use jiff::Timestamp;
use keel_application::{Database, ids};
use keel_infrastructure::sqlite::changes::{self, Change};
use keel_infrastructure::{AppState, clock::Clock, db, http, plugins, schedules};
use std::cell::RefCell;
use std::sync::Arc;
use tower::ServiceExt;
use wasm_bindgen::prelude::*;

#[wasm_bindgen]
pub struct Keel {
    files: Files,
    /// None only while its file is being replaced.
    open: RefCell<Option<Open>>,
}

#[derive(Clone)]
struct Open {
    routes: Router,
    state: AppState,
}

#[wasm_bindgen]
pub struct Answer {
    pub status: u16,
    #[wasm_bindgen(getter_with_clone)]
    pub kind: String,
    /// How to save it, when it is a file.
    #[wasm_bindgen(getter_with_clone)]
    pub disposition: String,
    #[wasm_bindgen(getter_with_clone)]
    pub body: Vec<u8>,
}

fn wrong(e: impl std::fmt::Display) -> JsError {
    JsError::new(&e.to_string())
}

/// During a change it is always the same moment: it has to leave the same when it is done again.
fn now() -> Timestamp {
    let fixed = changes::moment().and_then(|at| Timestamp::from_millisecond(at).ok());
    fixed.unwrap_or_else(Timestamp::now)
}

async fn open(files: &Files) -> Result<Open, JsError> {
    let db = db::Db::open(files::CURRENT, |c, _| {
        files.forget(files::BEFORE).map_err(|_| db::DbError::Unreadable)?;
        c.execute("VACUUM INTO ?1", [files::BEFORE])?;
        Ok(())
    })
    .map_err(wrong)?;
    with(db, files::keep).await
}

/// Everything that answers, over that database.
async fn with(db: db::Db, keep: fn(&[u8]) -> Result<(), String>) -> Result<Open, JsError> {
    let clock = Clock::with(now).map_err(wrong)?;
    let region = Database::read(&db, |c| c.region()).await.map_err(wrong)?;
    clock.move_to(&region.zone);
    let state = AppState {
        user: "local".into(),
        db,
        clock,
        shelf: plugins::Shelf,
        keep,
        price_wanted: Arc::new(tokio::sync::Notify::new()),
    };
    let routes = Router::new()
        .nest("/api", http::routes::finances().fallback(http::routes::unknown))
        .layer(Extension(state.clone()));
    Ok(Open { routes, state })
}

#[wasm_bindgen]
impl Keel {
    /// Opens what this browser keeps, or starts from nothing.
    pub async fn start() -> Result<Keel, JsError> {
        let files = Files::take().await?;
        let open = open(&files).await?;
        Ok(Self { files, open: RefCell::new(Some(open)) })
    }

    fn current(&self) -> Result<Open, JsError> {
        self.open.borrow().clone().ok_or_else(|| JsError::new("closed"))
    }

    pub async fn answer(
        &self,
        method: String,
        path: String,
        kind: Option<String>,
        body: Vec<u8>,
    ) -> Result<Answer, JsError> {
        let routes = self.current()?.routes;
        if method != "GET" {
            let (id, at) = (ids::new(), Timestamp::now().as_millisecond());
            let (method, path, kind, body) =
                (method.clone(), path.clone(), kind.clone(), body.clone());
            changes::doing(Some(Change { id, at, method, path, kind, body }));
        }
        let answer = Self::ask(routes, method, path, kind, body).await;
        changes::doing(None);
        answer
    }

    async fn ask(
        routes: Router,
        method: String,
        path: String,
        kind: Option<String>,
        body: Vec<u8>,
    ) -> Result<Answer, JsError> {
        let mut request = Request::builder().method(method.as_str()).uri(path);
        if let Some(kind) = kind {
            request = request.header(header::CONTENT_TYPE, kind);
        }
        let request = request.body(Body::from(body)).map_err(wrong)?;
        let response = routes.oneshot(request).await.map_err(wrong)?;
        let status = response.status().as_u16();
        let said = |name| {
            let value = response.headers().get(name).and_then(|v| v.to_str().ok());
            value.unwrap_or_default().to_owned()
        };
        let (kind, disposition) = (said(header::CONTENT_TYPE), said(header::CONTENT_DISPOSITION));
        let body = response.into_body().collect().await.map_err(wrong)?.to_bytes().to_vec();
        Ok(Answer { status, kind, disposition, body })
    }

    /// Records the automatic ones that arrived. How many there were.
    pub async fn catch_up(&self) -> Result<usize, JsError> {
        let state = self.current()?.state;
        schedules::occurrences::catch_up(&state).await.map_err(wrong)
    }

    /// Everything, in a file like the backups of the server.
    pub fn copy(&self) -> Result<Vec<u8>, JsError> {
        self.current()?.state.db.bytes().map_err(wrong)
    }

    /// The copy from before the last big change, if there is one.
    pub fn before(&self) -> Result<Option<Vec<u8>>, JsError> {
        self.files.before()
    }

    /// Puts a copy in the place of what there is, which is kept until the next time.
    /// If it is not a readable copy of Keel, nothing changes.
    pub async fn restore(&self, bytes: Vec<u8>) -> Result<(), JsError> {
        let bytes = db::from_copy(&bytes).map_err(wrong)?;
        self.open.replace(None);
        let replaced = self.files.replace(&bytes);
        let opened = open(&self.files).await?;
        self.open.replace(Some(opened));
        replaced
    }
}
