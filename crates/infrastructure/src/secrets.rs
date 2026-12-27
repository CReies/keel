//! Encrypts the keys of other services. The secret lives in a file next to the database, and not
//! in it: a backup alone does not reveal them.

use crate::error::{ApiError, ApiResult};
use ring::aead::{AES_256_GCM, Aad, LessSafeKey, NONCE_LEN, Nonce, UnboundKey};
use std::io::Write;
use std::path::{Path, PathBuf};

const FILE: &str = "secret.key";
const SIZE: usize = 32;

#[derive(Clone)]
pub struct Secrets {
    path: PathBuf,
}

impl Secrets {
    pub fn new(folder: &Path) -> Self {
        Self { path: folder.join(FILE) }
    }

    /// `purpose` ties the text to its use: one key cannot be read as if it were another.
    pub fn seal(&self, purpose: &str, text: &str) -> ApiResult<String> {
        let key = match self.key()? {
            Some(key) => key,
            None => self.create()?,
        };
        let mut nonce = [0_u8; NONCE_LEN];
        getrandom::fill(&mut nonce).map_err(internal)?;
        let mut data = text.as_bytes().to_vec();
        key.seal_in_place_append_tag(
            Nonce::assume_unique_for_key(nonce),
            Aad::from(purpose.as_bytes()),
            &mut data,
        )
        .map_err(internal)?;
        Ok(format!("{}{}", hex::encode(nonce), hex::encode(data)))
    }

    /// `None` if it was encrypted with another secret, as after restoring in another machine.
    pub fn open(&self, purpose: &str, sealed: &str) -> ApiResult<Option<String>> {
        let Some(key) = self.key()? else { return Ok(None) };
        let Ok(mut data) = hex::decode(sealed) else { return Ok(None) };
        if data.len() < NONCE_LEN {
            return Ok(None);
        }
        let mut text = data.split_off(NONCE_LEN);
        let nonce = Nonce::try_assume_unique_for_key(&data).map_err(internal)?;
        let opened = key.open_in_place(nonce, Aad::from(purpose.as_bytes()), &mut text);
        Ok(opened.ok().and_then(|t| String::from_utf8(t.to_vec()).ok()))
    }

    fn key(&self) -> ApiResult<Option<LessSafeKey>> {
        let text = match std::fs::read_to_string(&self.path) {
            Ok(text) => text,
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => return Ok(None),
            Err(e) => return Err(internal(e)),
        };
        let bytes = hex::decode(text.trim()).map_err(internal)?;
        Ok(Some(LessSafeKey::new(UnboundKey::new(&AES_256_GCM, &bytes).map_err(internal)?)))
    }

    fn create(&self) -> ApiResult<LessSafeKey> {
        let mut bytes = [0_u8; SIZE];
        getrandom::fill(&mut bytes).map_err(internal)?;
        let mut options = std::fs::OpenOptions::new();
        // If there already was one, it is not replaced: something is encrypted with it.
        options.write(true).create_new(true);
        #[cfg(unix)]
        {
            use std::os::unix::fs::OpenOptionsExt;
            options.mode(0o600);
        }
        let mut file = options.open(&self.path).map_err(internal)?;
        file.write_all(hex::encode(bytes).as_bytes()).map_err(internal)?;
        file.sync_all().map_err(internal)?;
        Ok(LessSafeKey::new(UnboundKey::new(&AES_256_GCM, &bytes).map_err(internal)?))
    }
}

fn internal(e: impl std::fmt::Display) -> ApiError {
    ApiError::Internal(format!("secrets: {e}"))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn opens_only_with_its_secret_and_for_its_purpose() {
        let (one, other) = (tempfile::tempdir().unwrap(), tempfile::tempdir().unwrap());
        let s = Secrets::new(one.path());
        let sealed = s.seal("model", "made-up-key").unwrap();
        assert!(!sealed.contains("made-up"));
        assert_ne!(sealed, s.seal("model", "made-up-key").unwrap());
        assert_eq!(s.open("model", &sealed).unwrap().as_deref(), Some("made-up-key"));
        assert_eq!(s.open("voice", &sealed).unwrap(), None);

        let elsewhere = Secrets::new(other.path());
        assert_eq!(elsewhere.open("model", &sealed).unwrap(), None);
        elsewhere.seal("model", "x").unwrap();
        assert_eq!(elsewhere.open("model", &sealed).unwrap(), None);
        for broken in ["", "zz", "00", &sealed[..40]] {
            assert_eq!(s.open("model", broken).unwrap(), None);
        }
    }
}

impl keel_application::vault::Vault for Secrets {
    fn seal(&self, purpose: &str, text: &str) -> keel_application::error::AppResult<String> {
        Ok(self.seal(purpose, text)?)
    }
    fn open(
        &self,
        purpose: &str,
        sealed: &str,
    ) -> keel_application::error::AppResult<Option<String>> {
        Ok(self.open(purpose, sealed)?)
    }
}
