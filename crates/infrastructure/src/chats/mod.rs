//! The assistant in the chats of other services. Keel goes out to them, so no port has to be opened.
//! There is one bot of each service for everyone: it only answers those who wrote it the code that
//! Keel showed them, and each one only about their own finances.

pub mod cards;
pub mod explain;
pub mod links;
mod settings;
pub mod talk;

pub use settings::routes;

use crate::Hub;
use crate::config::Config;
use crate::error::ErrorCode;
use std::sync::atomic::AtomicBool;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Service {
    Discord,
    Telegram,
}

/// What the task that listens to a service shares with the rest.
#[derive(Default)]
pub struct Link {
    pub changed: tokio::sync::Notify,
    pub connected: AtomicBool,
    /// The service no longer accepts the token.
    pub rejected: AtomicBool,
}

/// Who a token belongs to.
pub struct Identity {
    pub id: String,
    pub name: String,
}

impl Service {
    /// As it is in the tables, in the addresses and in what is encrypted.
    pub fn code(self) -> &'static str {
        match self {
            Self::Discord => "discord",
            Self::Telegram => "telegram",
        }
    }

    pub fn name(self) -> &'static str {
        match self {
            Self::Discord => "Discord",
            Self::Telegram => "Telegram",
        }
    }

    pub fn base(self, config: &Config) -> Option<String> {
        match self {
            Self::Discord => config.discord.clone(),
            Self::Telegram => config.telegram.clone(),
        }
    }

    pub fn link(self, h: &Hub) -> &Link {
        match self {
            Self::Discord => &h.discord,
            Self::Telegram => &h.telegram,
        }
    }

    pub fn off(self) -> ErrorCode {
        match self {
            Self::Discord => ErrorCode::DiscordOff,
            Self::Telegram => ErrorCode::TelegramOff,
        }
    }

    pub fn token_rejected(self) -> ErrorCode {
        match self {
            Self::Discord => ErrorCode::DiscordTokenRejected,
            Self::Telegram => ErrorCode::TelegramTokenRejected,
        }
    }
}
