use crate::config::Config;
use crate::db::{self, Db, DbError};
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::{AppState, clock::Clock};
use axum::{
    Json,
    extract::{Path, State},
    http::header,
    response::IntoResponse,
};
use jiff::civil::Date;
use rusqlite::{Connection, OpenFlags, backup::Backup};
use serde::Serialize;
use std::collections::BTreeSet;
use std::path::Path as FsPath;
use std::time::Duration;
use ts_rs::TS;

const PREFIX: &str = "keel-";
const PRIOR_PREFIX: &str = "before-";

#[derive(Serialize, TS)]
#[ts(export)]
pub struct BackupFile {
    pub name: String,
    pub bytes: u64,
    /// Seconds since 1970.
    pub created_at: i64,
}

fn date_of(name: &str) -> Option<Date> {
    name.strip_prefix(PREFIX)?.strip_suffix(".db")?.parse().ok()
}

/// The 7 most recent, the last of each of 4 weeks and of each of 12 months.
pub fn to_keep(dates: &BTreeSet<Date>) -> BTreeSet<Date> {
    let mut kept: BTreeSet<Date> = dates.iter().rev().take(7).copied().collect();
    let mut weeks = BTreeSet::new();
    let mut months = BTreeSet::new();
    for f in dates.iter().rev() {
        let s = f.iso_week_date();
        if weeks.len() < 4 && weeks.insert((s.year(), s.week())) {
            kept.insert(*f);
        }
        if months.len() < 12 && months.insert((f.year(), f.month())) {
            kept.insert(*f);
        }
    }
    kept
}

fn read_folder(folder: &FsPath) -> std::io::Result<Vec<BackupFile>> {
    let mut list = vec![];
    for entry in std::fs::read_dir(folder)? {
        let entry = entry?;
        let name = entry.file_name().to_string_lossy().into_owned();
        if !name.ends_with(".db") || !(date_of(&name).is_some() || name.starts_with(PRIOR_PREFIX)) {
            continue;
        }
        let data = entry.metadata()?;
        let created = jiff::Timestamp::try_from(data.modified()?).map_or(0, |t| t.as_second());
        list.push(BackupFile { name, bytes: data.len(), created_at: created });
    }
    list.sort_by(|a, b| (b.created_at, &b.name).cmp(&(a.created_at, &a.name)));
    Ok(list)
}

/// Only removes backups that Keel created and that are no longer needed.
fn rotate(folder: &FsPath) -> std::io::Result<()> {
    let list = read_folder(folder)?;
    let kept = to_keep(&list.iter().filter_map(|r| date_of(&r.name)).collect());
    let prior = list.iter().filter(|r| r.name.starts_with(PRIOR_PREFIX)).skip(10);
    let old = list.iter().filter(|r| date_of(&r.name).is_some_and(|f| !kept.contains(&f)));
    for r in old.chain(prior) {
        std::fs::remove_file(folder.join(&r.name))?;
    }
    Ok(())
}

/// Copies, checks that the copy can be read and only then replaces today's backup.
pub async fn run(db: &Db, folder: &FsPath, today: Date) -> ApiResult<()> {
    let file = |e: std::io::Error| ApiError::Internal(format!("backup: {e}"));
    let partial = format!("partial-{}", uuid::Uuid::now_v7());
    let path = db.copy(folder.into(), partial).await?;
    let copy = Connection::open_with_flags(&path, OpenFlags::SQLITE_OPEN_READ_ONLY)?;
    let check = db::check(&copy);
    drop(copy);
    if let Err(e) = check {
        std::fs::remove_file(&path).map_err(file)?;
        return Err(ApiError::Internal(format!("the backup is not valid: {e}")));
    }
    std::fs::rename(&path, folder.join(format!("{PREFIX}{today}.db"))).map_err(file)?;
    rotate(folder).map_err(file)
}

/// Backup taken before a big change, such as an import.
pub async fn before(e: &AppState, action: &str) -> ApiResult<()> {
    let name =
        format!("{PRIOR_PREFIX}{action}-{}-{}", e.clock.today(), uuid::Uuid::now_v7().simple());
    e.db.copy(e.config.backups.clone(), name).await?;
    Ok(())
}

/// Makes today's backup as soon as it is missing, even if the machine was off at that time.
pub async fn watch(e: AppState) {
    loop {
        let today = e.clock.today();
        let folder = &e.config.backups;
        if !folder.join(format!("{PREFIX}{today}.db")).exists() {
            match run(&e.db, folder, today).await {
                Ok(()) => tracing::info!(%today, "daily backup ready"),
                Err(x) => tracing::error!(error = ?x, "daily backup failed"),
            }
        }
        tokio::time::sleep(Duration::from_secs(15 * 60)).await;
    }
}

pub async fn list(State(e): State<AppState>) -> ApiResult<Json<Vec<BackupFile>>> {
    match read_folder(&e.config.backups) {
        Ok(list) => Ok(Json(list)),
        Err(x) if x.kind() == std::io::ErrorKind::NotFound => Ok(Json(vec![])),
        Err(x) => Err(ApiError::Internal(x.to_string())),
    }
}

pub async fn back_up_now(state: State<AppState>) -> ApiResult<Json<Vec<BackupFile>>> {
    run(&state.db, &state.config.backups, state.clock.today()).await?;
    list(state).await
}

pub async fn download(
    State(e): State<AppState>,
    Path(name): Path<String>,
) -> ApiResult<impl IntoResponse> {
    // Only what is on the list is served: the name is never used as a free path.
    let list = read_folder(&e.config.backups).map_err(|x| ApiError::Internal(x.to_string()))?;
    let r = list
        .into_iter()
        .find(|r| r.name == name)
        .ok_or(ApiError::NotFound(ErrorCode::BackupNotFound))?;
    let data = tokio::fs::read(e.config.backups.join(&r.name))
        .await
        .map_err(|x| ApiError::Internal(x.to_string()))?;
    let headers = [
        (header::CONTENT_TYPE, "application/vnd.sqlite3".to_owned()),
        (header::CONTENT_DISPOSITION, format!("attachment; filename=\"{}\"", r.name)),
    ];
    Ok((headers, data))
}

/// Replaces the database with a backup. The current database is saved first.
pub fn restore(config: &Config, copy: &FsPath, clock: &Clock) -> Result<(), DbError> {
    let source = Connection::open_with_flags(copy, OpenFlags::SQLITE_OPEN_READ_ONLY)?;
    db::check(&source)?;
    std::fs::create_dir_all(&config.data)?;
    let path = config.data.join("keel.db");
    let existed = path.exists();
    let mut target = Connection::open(&path)?;
    if existed {
        let name = format!("{PRIOR_PREFIX}restore-{}-{}", clock.today(), clock.seconds());
        db::copy(&target, &config.backups, &name)?;
    }
    Backup::new(&source, &mut target)?.run_to_completion(1000, Duration::ZERO, None)?;
    drop(target);
    // Opening it applies any missing migrations.
    Db::open(&config.data, clock.seconds())?;
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use jiff::{ToSpan, civil::date};

    #[test]
    fn keeps_days_weeks_and_months() {
        let start = date(2026, 1, 1);
        let all: BTreeSet<Date> = (0..500).map(|i| start + i.days()).collect();
        let q = to_keep(&all);
        let last = *all.last().unwrap();
        assert!((0..7).all(|i| q.contains(&(last - i.days()))));
        assert!(q.contains(&date(2027, 4, 30)) && q.contains(&date(2026, 6, 30)));
        assert!(!q.contains(&date(2026, 5, 31)));
        assert!(q.len() <= 7 + 4 + 12);
        assert_eq!(to_keep(&q), q, "rotating again removes nothing else");
    }

    #[test]
    fn recognizes_only_its_own_files() {
        assert_eq!(date_of("keel-2027-03-01.db"), Some(date(2027, 3, 1)));
        assert_eq!(date_of("keel-notes.db"), None);
        assert_eq!(date_of("other-2027-03-01.db"), None);
    }
}
