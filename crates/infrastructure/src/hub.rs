//! The whole installation: who uses it and where the finances of each one are.

mod old;

use self::old::Old;
use crate::error::{ApiError, ApiResult};
use crate::sqlite::Sqlite;
use crate::{
    AppState, assistant, backups, chats, clock::Clock, config::Config, db::Db, discord, plugins,
    prices, secrets::Secrets, session, telegram,
};
use keel_application::region::RegionReads;
pub use keel_application::users::FIRST_NAME;
use rusqlite::{OptionalExtension, params};
use std::collections::HashMap;
use std::path::PathBuf;
use std::sync::Arc;
use tokio::sync::Mutex;
use uuid::Uuid;

#[derive(Clone)]
pub struct Hub {
    /// Users, sessions and the bot. Never the finances of anyone.
    pub system: Db,
    pub clock: Clock,
    pub config: Arc<Config>,
    pub login_guard: Arc<session::LoginGuard>,
    pub discord: Arc<chats::Link>,
    pub telegram: Arc<chats::Link>,
    /// The one that encrypts the token of the bot.
    pub secrets: Secrets,
    pub shelf: plugins::Shelf,
    pub services: assistant::Services,
    price_wanted: Arc<tokio::sync::Notify>,
    funds: Arc<prices::FundList>,
    open: Arc<Mutex<HashMap<String, AppState>>>,
}

/// The folders of a person: the finances and their backups.
pub fn folders(config: &Config, user: &str, admin: bool) -> (PathBuf, PathBuf) {
    if admin {
        // Where they always were: an earlier version of Keel still finds them.
        return (config.data.clone(), config.backups.clone());
    }
    (config.data.join("users").join(user), config.backups.join("users").join(user))
}

/// Where the backups of the users and their sessions go. They are not in the list of anyone.
pub fn system_backups(config: &Config) -> PathBuf {
    config.backups.join("system")
}

fn internal(e: impl std::fmt::Display) -> ApiError {
    ApiError::Internal(e.to_string())
}

impl Hub {
    pub async fn open(config: Config, clock: Clock) -> ApiResult<Self> {
        let now = clock.seconds();
        let system =
            Db::open_system(&config.data, &system_backups(&config), now).map_err(internal)?;
        let secrets = Secrets::new(&config.data);
        let shelf = plugins::Shelf {
            system: system.clone(),
            list: config.plugins.clone(),
            sites: config.plugin_sites.clone(),
            secrets: secrets.clone(),
        };
        let services = assistant::Services::load(&system, &config.providers).await?;
        let hub = Self {
            system,
            shelf,
            services,
            secrets,
            clock,
            config: Arc::new(config),
            login_guard: Arc::default(),
            discord: Arc::default(),
            telegram: Arc::default(),
            price_wanted: Arc::default(),
            funds: Arc::default(),
            open: Arc::default(),
        };
        hub.settle_in().await?;
        Ok(hub)
    }

    /// The Keel of a single person becomes the one of the first user. Its database does not change:
    /// the version before this one can still open it.
    async fn settle_in(&self) -> ApiResult<()> {
        if self.system.read(|c| Ok(c.prepare("SELECT 1 FROM users")?.exists([])?)).await? {
            return Ok(());
        }
        let (folder, copies) = folders(&self.config, "", true);
        let now = self.clock.seconds();
        let first = Db::open(&folder, &copies, now).map_err(internal)?;
        let old = first.read(Old::read).await?;
        if old.password.is_some() {
            let path = first.copy(copies, format!("before-users-{now}")).await?;
            tracing::info!(copy = %path.display(), "backup taken before having users");
        }
        self.system
            .write(move |c| {
                let id = Uuid::now_v7().to_string();
                c.execute(
                    "INSERT INTO users (id, name, admin, password, created_at)
                     VALUES (?1, ?2, 1, ?3, ?4)",
                    params![id, FIRST_NAME, old.password, now],
                )?;
                for s in &old.sessions {
                    c.execute(
                        "INSERT INTO sessions (fingerprint, user_id, created_at, expires_at, seen_at, device)
                         VALUES (?1, ?2, ?3, ?4, ?5, ?6)",
                        params![s.fingerprint, id, s.created_at, s.expires_at, s.seen_at, s.device],
                    )?;
                }
                if let Some(b) = &old.bot {
                    c.execute(
                        "INSERT INTO discord_bot VALUES (1, ?1, ?2, ?3)",
                        [&b.token, &b.app_id, &b.bot_name],
                    )?;
                    c.execute(
                        "INSERT INTO discord_links (user_id, discord_id, discord_name, conversation_id)
                         VALUES (?1, ?2, ?3, ?4)",
                        params![id, b.user_id, b.user_name, b.conversation_id],
                    )?;
                }
                Ok(())
            })
            .await
    }

    /// The finances of one person, opened the first time they are needed.
    pub async fn person(&self, id: &str) -> ApiResult<AppState> {
        if let Some(e) = self.open.lock().await.get(id) {
            return Ok(e.clone());
        }
        // In its own task: whoever asked may leave halfway, and nobody else can open it until it ends.
        let (hub, id) = (self.clone(), id.to_owned());
        tokio::spawn(async move { hub.open_person(&id).await }).await.map_err(internal)?
    }

    async fn open_person(&self, id: &str) -> ApiResult<AppState> {
        let mut open = self.open.lock().await;
        if let Some(e) = open.get(id) {
            return Ok(e.clone());
        }
        let user = id.to_owned();
        let admin = self
            .system
            .read(move |c| {
                let mut s = c.prepare_cached("SELECT admin FROM users WHERE id = ?1")?;
                Ok(s.query_row([user], |f| f.get::<_, bool>(0)).optional()?)
            })
            .await?
            .ok_or(ApiError::NoSession)?;
        let (folder, backups) = folders(&self.config, id, admin);
        let (place, copies, now) = (folder.clone(), backups.clone(), self.clock.seconds());
        let db = tokio::task::spawn_blocking(move || Db::open(&place, &copies, now))
            .await
            .map_err(internal)?
            .map_err(internal)?;
        let region = db.read(|c| Ok(Sqlite(c).region()?)).await?;
        let e = AppState {
            user: id.into(),
            db,
            backups,
            secrets: Secrets::new(&folder),
            clock: self.clock.in_zone(&region.zone),
            config: self.config.clone(),
            price_wanted: self.price_wanted.clone(),
            funds: self.funds.clone(),
            shelf: self.shelf.clone(),
            services: self.services.clone(),
        };
        assistant::mark_interrupted(&e).await?;
        open.insert(id.to_owned(), e.clone());
        Ok(e)
    }

    /// Everyone who can get in, for the tasks. What fails for one does not stop the others.
    pub async fn people(&self) -> Vec<AppState> {
        let ids = self
            .system
            .read(|c| {
                let mut s =
                    c.prepare_cached("SELECT id FROM users WHERE active = 1 ORDER BY id")?;
                let ids = s.query_map([], |f| f.get(0))?.collect::<Result<Vec<String>, _>>()?;
                Ok(ids)
            })
            .await
            .unwrap_or_else(|x| {
                tracing::error!(error = ?x, "the users could not be read");
                vec![]
            });
        let mut people = vec![];
        for id in ids {
            match self.person(&id).await {
                Ok(e) => people.push(e),
                Err(x) => tracing::error!(user = %id, error = ?x, "a database could not be opened"),
            }
        }
        people
    }

    /// Asks for the prices without waiting for the next round.
    pub fn want_prices(&self) {
        self.price_wanted.notify_one();
    }

    /// Runs the tasks of everyone until Keel stops.
    pub fn start_tasks(&self) {
        tokio::spawn(backups::watch(self.clone()));
        tokio::spawn(crate::schedules::occurrences::watch(self.clone()));
        tokio::spawn(prices::watch(self.clone(), self.price_wanted.clone()));
        tokio::spawn(assistant::watch(self.clone()));
        tokio::spawn(discord::watch(self.clone()));
        tokio::spawn(telegram::watch(self.clone()));
    }
}
