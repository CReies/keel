use crate::config::Config;
use crate::db::{self, Db, DbError};
use crate::error::{ApiError, ApiResult, ErrorCode};
use crate::{AppState, Hub, clock::Clock, hub, users};
use axum::{Json, extract::Path, http::header, response::IntoResponse};
use jiff::civil::Date;
use rusqlite::{Connection, OpenFlags, backup::Backup};
use serde::Serialize;
use std::collections::BTreeSet;
use std::path::{Path as FsPath, PathBuf};
use std::time::Duration;
use ts_rs::TS;

const PREFIX: &str = "keel-";
const PRIOR_PREFIX: &str = "before-";

#[derive(Serialize, TS)]
#[ts(export, export_to = "settings/")]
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
    let entries = match std::fs::read_dir(folder) {
        // Until the first one is made.
        Err(e) if e.kind() == std::io::ErrorKind::NotFound => return Ok(list),
        entries => entries?,
    };
    for entry in entries {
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

/// What let the only user of an earlier version in. It is no longer used, and whoever has a copy
/// of the finances must not get a password with it.
fn strip(copy: &Connection) -> Result<(), DbError> {
    if db::is_system(copy)? {
        return Ok(());
    }
    copy.pragma_update(None, "secure_delete", true)?;
    copy.execute("DELETE FROM settings WHERE key IN ('password', 'initial_code')", [])?;
    copy.execute("DELETE FROM sessions WHERE fingerprint IS NOT NULL", [])?;
    copy.execute("DELETE FROM discord WHERE id = 1", [])?;
    Ok(())
}

/// Copies, checks that the copy can be read and only then replaces today's backup.
pub async fn run(db: &Db, folder: &FsPath, today: Date) -> ApiResult<()> {
    let partial = format!("partial-{}", uuid::Uuid::now_v7());
    let path = db.copy(folder.into(), partial).await?;
    let folder = folder.to_owned();
    db::in_thread(move || finish(&folder, path, today)).await
}

fn finish(folder: &FsPath, path: PathBuf, today: Date) -> ApiResult<()> {
    let file = |e: std::io::Error| ApiError::Internal(format!("backup: {e}"));
    let copy = Connection::open(&path)?;
    let check = strip(&copy).and_then(|()| db::check(&copy));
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
    let path = e.db.copy(e.backups.clone(), name).await?;
    db::in_thread(move || {
        strip(&Connection::open(path)?).map_err(|x| ApiError::Internal(x.to_string()))
    })
    .await
}

/// Makes today's backup as soon as it is missing, even if the machine was off at that time.
pub async fn watch(h: Hub) {
    loop {
        daily(&h).await;
        tokio::time::sleep(Duration::from_secs(15 * 60)).await;
    }
}

/// One of each person, in their own folder, and one of the users.
pub async fn daily(h: &Hub) {
    let today = h.clock.today();
    let mut wanted = vec![(h.system.clone(), hub::system_backups(&h.config))];
    wanted.extend(h.people().await.into_iter().map(|e| (e.db, e.backups)));
    for (db, folder) in wanted {
        if tokio::fs::metadata(folder.join(format!("{PREFIX}{today}.db"))).await.is_ok() {
            continue;
        }
        match run(&db, &folder, today).await {
            Ok(()) => tracing::info!(%today, folder = %folder.display(), "daily backup ready"),
            Err(x) => tracing::error!(error = ?x, "daily backup failed"),
        }
    }
}

pub async fn list(e: AppState) -> ApiResult<Json<Vec<BackupFile>>> {
    db::in_thread(move || {
        read_folder(&e.backups).map(Json).map_err(|x| ApiError::Internal(x.to_string()))
    })
    .await
}

pub async fn back_up_now(e: AppState) -> ApiResult<Json<Vec<BackupFile>>> {
    run(&e.db, &e.backups, e.clock.today()).await?;
    list(e).await
}

pub async fn download(e: AppState, Path(name): Path<String>) -> ApiResult<impl IntoResponse> {
    // Only what is on the list is served: the name is never used as a free path.
    let Json(list) = list(e.clone()).await?;
    let r = list
        .into_iter()
        .find(|r| r.name == name)
        .ok_or(ApiError::NotFound(ErrorCode::BackupNotFound))?;
    let data = tokio::fs::read(e.backups.join(&r.name))
        .await
        .map_err(|x| ApiError::Internal(x.to_string()))?;
    let headers = [
        (header::CONTENT_TYPE, "application/vnd.sqlite3".to_owned()),
        (header::CONTENT_DISPOSITION, format!("attachment; filename=\"{}\"", r.name)),
    ];
    Ok((headers, data))
}

/// Replaces the finances of a user with a backup, or the users themselves if it is a copy of them.
/// What there was is saved first. Without a name, it is the first user.
pub fn restore(
    config: &Config,
    copy: &FsPath,
    clock: &Clock,
    name: Option<&str>,
) -> Result<(), RestoreError> {
    let source = Connection::open_with_flags(copy, OpenFlags::SQLITE_OPEN_READ_ONLY)?;
    db::check(&source)?;
    let system = db::is_system(&source)?;
    let (folder, backups, file) = if system {
        (config.data.clone(), hub::system_backups(config), db::SYSTEM_FILE)
    } else {
        let (folder, backups) = owner(config, name)?;
        (folder, backups, db::FILE)
    };
    std::fs::create_dir_all(&folder).map_err(DbError::from)?;
    let path = folder.join(file);
    let existed = path.exists();
    let mut target = Connection::open(&path)?;
    if existed {
        let name = format!("{PRIOR_PREFIX}restore-{}-{}", clock.today(), clock.seconds());
        db::copy(&target, &backups, &name)?;
    }
    Backup::new(&source, &mut target)?.run_to_completion(1000, Duration::ZERO, None)?;
    drop(target);
    // Opening it applies any missing migrations.
    if system {
        Db::open_system(&folder, &backups, clock.seconds())?;
    } else {
        Db::open(&folder, &backups, clock.seconds())?;
    }
    Ok(())
}

#[derive(Debug, thiserror::Error)]
pub enum RestoreError {
    #[error(transparent)]
    Db(#[from] DbError),
    #[error("there is no user with that name. Invite them first in the settings")]
    NoUser,
}

impl From<rusqlite::Error> for RestoreError {
    fn from(e: rusqlite::Error) -> Self {
        Self::Db(e.into())
    }
}

/// The folders of a user. A new installation only has the first one, still without a name.
fn owner(config: &Config, name: Option<&str>) -> Result<(PathBuf, PathBuf), RestoreError> {
    let path = config.data.join(db::SYSTEM_FILE);
    let Some(name) = name else { return Ok(hub::folders(config, "", true)) };
    if !path.exists() {
        return Err(RestoreError::NoUser);
    }
    let c = Connection::open(path)?;
    let user = users::by_name(&c, Some(name)).map_err(|_| RestoreError::NoUser)?;
    Ok(hub::folders(config, &user.id, user.admin))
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

    #[tokio::test(flavor = "current_thread")]
    async fn checking_a_copy_runs_outside_the_request_thread() {
        let runtime = std::thread::current().id();
        let result = db::in_thread(move || {
            assert_ne!(runtime, std::thread::current().id());
            let folder = tempfile::tempdir().expect("temporary backups");
            let day = date(2027, 3, 1);
            let existing = folder.path().join("keel-2027-03-01.db");
            let partial = folder.path().join("partial-test");
            std::fs::write(&existing, b"previous").expect("previous copy");
            std::fs::write(&partial, b"unreadable").expect("partial copy");
            assert!(finish(folder.path(), partial, day).is_err());
            assert_eq!(std::fs::read(existing).expect("kept copy"), b"previous");
            Ok(())
        })
        .await;
        assert!(result.is_ok());
    }
}
