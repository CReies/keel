//! What makes the finances unreadable before they leave the device. Nobody else has the key: neither Google nor Keel.
//!
//! Every file is sealed with the same random key. That key travels too, but only inside of a `keyring`: locked once
//! with the phrase of the person and once with a recovery code.

mod code;
mod keyring;

pub use code::Code;
pub use keyring::Keyring;

use chacha20poly1305::aead::{Aead, KeyInit, Payload};
use chacha20poly1305::{XChaCha20Poly1305, XNonce};
use thiserror::Error;
use zeroize::Zeroizing;

const KEY: usize = 32;
const NONCE: usize = 24;
/// Goes first in every file. Another number is another way of sealing.
const FORMAT: u8 = 1;

#[derive(Debug, Error, PartialEq, Eq)]
pub enum VaultError {
    #[error("it does not open with that")]
    Wrong,
    #[error("it is damaged, or it is not of Keel")]
    Damaged,
    #[error("it was sealed by a newer Keel")]
    Newer,
    #[error("the phrase is too short")]
    ShortPhrase,
    #[error("the device gave no randomness, or no memory")]
    Device,
}

type Result<T> = std::result::Result<T, VaultError>;

fn random<const N: usize>() -> Result<[u8; N]> {
    let mut bytes = [0_u8; N];
    getrandom::fill(&mut bytes).map_err(|_| VaultError::Device)?;
    Ok(bytes)
}

/// Opens everything of a person. It is erased from memory when it is no longer used.
#[derive(Clone)]
pub struct Key(Zeroizing<[u8; KEY]>);

impl Key {
    pub fn new() -> Result<Self> {
        Ok(Self(Zeroizing::new(random()?)))
    }

    /// Only for the device that already opened it to keep it.
    pub fn bytes(&self) -> &[u8] {
        &*self.0
    }

    pub fn from_bytes(bytes: &[u8]) -> Result<Self> {
        let bytes = <[u8; KEY]>::try_from(bytes).map_err(|_| VaultError::Damaged)?;
        Ok(Self(Zeroizing::new(bytes)))
    }

    /// `name` ties it to its place: a file put in the place of another one does not open.
    pub fn seal(&self, name: &str, data: &[u8]) -> Result<Vec<u8>> {
        // So long that a random one is never repeated.
        let nonce = random::<NONCE>()?;
        let payload = Payload { msg: data, aad: name.as_bytes() };
        let sealed = self
            .cipher()?
            .encrypt(&XNonce::from(nonce), payload)
            .map_err(|_| VaultError::Device)?;
        let mut file = Vec::with_capacity(1 + NONCE + sealed.len());
        file.push(FORMAT);
        file.extend_from_slice(&nonce);
        file.extend_from_slice(&sealed);
        Ok(file)
    }

    pub fn open(&self, name: &str, file: &[u8]) -> Result<Vec<u8>> {
        let (format, rest) = file.split_first().ok_or(VaultError::Damaged)?;
        if *format > FORMAT {
            return Err(VaultError::Newer);
        }
        let (nonce, sealed) = rest.split_first_chunk::<NONCE>().ok_or(VaultError::Damaged)?;
        let payload = Payload { msg: sealed, aad: name.as_bytes() };
        self.cipher()?.decrypt(&XNonce::from(*nonce), payload).map_err(|_| VaultError::Wrong)
    }

    fn cipher(&self) -> Result<XChaCha20Poly1305> {
        XChaCha20Poly1305::new_from_slice(&*self.0).map_err(|_| VaultError::Device)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn opens_what_it_sealed_and_nothing_can_be_read_in_it() {
        let key = Key::new().unwrap();
        let data = b"Rent 1450000".repeat(50);
        let file = key.seal("changes/phone-1", &data).unwrap();
        assert_eq!(key.open("changes/phone-1", &file).unwrap(), data);
        assert!(!file.windows(4).any(|w| w == b"Rent"));
        // The same thing twice does not look the same.
        assert_ne!(key.seal("changes/phone-1", &data).unwrap(), file);
        let kept = Key::from_bytes(key.bytes()).unwrap();
        assert_eq!(kept.open("changes/phone-1", &file).unwrap(), data);
    }

    #[test]
    fn a_changed_moved_or_cut_file_does_not_open() {
        let key = Key::new().unwrap();
        let file = key.seal("a", b"Rent").unwrap();
        assert_eq!(key.open("b", &file), Err(VaultError::Wrong));
        assert_eq!(Key::new().unwrap().open("a", &file), Err(VaultError::Wrong));
        for i in 1..file.len() {
            let mut changed = file.clone();
            changed[i] ^= 1;
            assert_eq!(key.open("a", &changed), Err(VaultError::Wrong), "{i}");
            assert!(key.open("a", &file[..i]).is_err(), "{i}");
        }
        assert_eq!(key.open("a", &[]), Err(VaultError::Damaged));
        assert_eq!(key.open("a", &[9, 1, 2]), Err(VaultError::Newer));
    }
}
