//! Keel without a server: it answers what the server would, over the files of a device.
//! Everything happens in the thread that asks, one request at a time.

pub mod disk;
pub mod files;
mod sharing;

use axum::{
    Extension, Router,
    body::Body,
    http::{Request, header},
};
use files::{BEFORE, CURRENT, Files};
use http_body_util::BodyExt;
use jiff::Timestamp;
use keel_application::{Database, ids};
use keel_infrastructure::sqlite::changes::{self, Change};
use keel_infrastructure::{AppState, Keep, clock::Clock, db, http, plugins, schedules};
use std::cell::RefCell;
use std::sync::Arc;
use tower::ServiceExt;

/// Why it could not be done: one word when the person has to know it.
#[derive(Debug, thiserror::Error)]
#[error("{0}")]
pub struct Failed(pub String);

pub type Done<T> = Result<T, Failed>;

fn wrong(e: impl std::fmt::Display) -> Failed {
    Failed(e.to_string())
}

pub struct Keel<F> {
    files: F,
    /// None only while its file is being replaced.
    open: RefCell<Option<Open>>,
}

#[derive(Clone)]
struct Open {
    routes: Router,
    state: AppState,
}

/// What is asked, as it would be asked to a server.
pub struct Asked {
    pub method: String,
    pub path: String,
    pub kind: Option<String>,
    pub body: Vec<u8>,
}

pub struct Answer {
    pub status: u16,
    pub kind: String,
    /// How to save it, when it is a file.
    pub disposition: String,
    pub body: Vec<u8>,
}

/// During a change it is always the same moment: it has to leave the same when it is done again.
fn now() -> Timestamp {
    let fixed = changes::moment().and_then(|at| Timestamp::from_millisecond(at).ok());
    fixed.unwrap_or_else(Timestamp::now)
}

async fn open<F: Files>(files: &F) -> Done<Open> {
    let db = db::Db::open(&files.place(CURRENT), |c, _| {
        files.remove(BEFORE).map_err(|_| db::DbError::Unreadable)?;
        c.execute("VACUUM INTO ?1", [files.place(BEFORE)])?;
        Ok(())
    })
    .map_err(wrong)?;
    with(db, files.keeper()).await
}

/// Everything that answers, over that database.
async fn with(db: db::Db, keep: Keep) -> Done<Open> {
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

async fn ask(routes: Router, a: Asked) -> Done<Answer> {
    let mut request = Request::builder().method(a.method.as_str()).uri(a.path);
    if let Some(kind) = a.kind {
        request = request.header(header::CONTENT_TYPE, kind);
    }
    let request = request.body(Body::from(a.body)).map_err(wrong)?;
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

impl<F: Files> Keel<F> {
    /// Opens what this device keeps, or starts from nothing.
    pub async fn start(files: F) -> Done<Self> {
        files::finish(&files)?;
        let open = open(&files).await?;
        Ok(Self { files, open: RefCell::new(Some(open)) })
    }

    fn current(&self) -> Done<Open> {
        self.open.borrow().clone().ok_or_else(|| wrong("closed"))
    }

    pub async fn answer(&self, a: Asked) -> Done<Answer> {
        let routes = self.current()?.routes;
        if a.method != "GET" {
            let (id, at) = (ids::new(), Timestamp::now().as_millisecond());
            let (method, path) = (a.method.clone(), a.path.clone());
            let (kind, body) = (a.kind.clone(), a.body.clone());
            changes::doing(Some(Change { id, at, method, path, kind, body }));
        }
        let answer = ask(routes, a).await;
        changes::doing(None);
        answer
    }

    /// Records the automatic ones that arrived. How many there were.
    pub async fn catch_up(&self) -> Done<usize> {
        let state = self.current()?.state;
        schedules::occurrences::catch_up(&state).await.map_err(wrong)
    }

    /// Everything, in a file like the backups of the server.
    pub fn copy(&self) -> Done<Vec<u8>> {
        self.current()?.state.db.bytes().map_err(wrong)
    }

    /// The copy from before the last big change, if there is one.
    pub fn before(&self) -> Done<Option<Vec<u8>>> {
        self.files.has(BEFORE)?.then(|| self.files.read(BEFORE)).transpose()
    }

    /// Puts a copy in the place of what there is, which is kept until the next time.
    /// If it is not a readable copy of Keel, nothing changes.
    pub async fn restore(&self, bytes: Vec<u8>) -> Done<()> {
        let bytes = db::from_copy(&bytes).map_err(wrong)?;
        self.open.replace(None);
        let replaced = files::replace(&self.files, &bytes);
        let opened = open(&self.files).await?;
        self.open.replace(Some(opened));
        replaced
    }
}

#[cfg(test)]
mod tests;
