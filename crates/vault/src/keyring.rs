//! The only file that is not sealed with the key, because it is what gives it: locked with a phrase and with a code.

use crate::{Code, Key, Result, VaultError, random};
use argon2::{Algorithm, Argon2, Params, Version};
use base64::{Engine, engine::general_purpose::STANDARD};
use serde::{Deserialize, Serialize};
use unicode_normalization::UnicodeNormalization;
use zeroize::Zeroizing;

const FORMAT: u32 = 1;
const SALT: usize = 16;
/// Enough that a program cannot guess it by trying the most common ones.
pub const SHORTEST: usize = 12;

/// How much trying a phrase costs: about a second in a phone, and as much to whoever wants to guess it.
const MEMORY: u32 = 64 * 1024;
const ROUNDS: u32 = 3;
/// What a file may ask of this device, so that a made-up one does not leave it without memory.
const MOST_MEMORY: u32 = 256 * 1024;
const MOST_ROUNDS: u32 = 10;

#[derive(Debug, Clone, Serialize, Deserialize)]
struct Lock {
    /// In KiB.
    memory: u32,
    rounds: u32,
    salt: String,
    key: String,
}

/// It can be seen by anyone: without the phrase or the code it says nothing.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Keyring {
    phrase: Lock,
    code: Lock,
}

#[derive(Serialize, Deserialize)]
struct File {
    format: u32,
    #[serde(flatten)]
    keyring: Keyring,
}

#[derive(Deserialize)]
struct Format {
    format: u32,
}

/// The same phrase, however each keyboard writes its accents and however many spaces there are.
fn clean(phrase: &str) -> Zeroizing<String> {
    let composed: Zeroizing<String> = Zeroizing::new(phrase.nfkc().collect());
    Zeroizing::new(composed.split_whitespace().collect::<Vec<_>>().join(" "))
}

fn derived(secret: &str, salt: &[u8], memory: u32, rounds: u32) -> Result<Key> {
    let params = Params::new(memory, rounds, 1, None).map_err(|_| VaultError::Damaged)?;
    let mut bytes = Zeroizing::new([0_u8; 32]);
    Argon2::new(Algorithm::Argon2id, Version::V0x13, params)
        .hash_password_into(secret.as_bytes(), salt, &mut *bytes)
        .map_err(|_| VaultError::Device)?;
    Key::from_bytes(&*bytes)
}

impl Lock {
    fn new(key: &Key, purpose: &str, secret: &str) -> Result<Self> {
        let salt = random::<SALT>()?;
        let sealed = derived(secret, &salt, MEMORY, ROUNDS)?.seal(purpose, key.bytes())?;
        let (salt, key) = (STANDARD.encode(salt), STANDARD.encode(sealed));
        Ok(Self { memory: MEMORY, rounds: ROUNDS, salt, key })
    }

    fn open(&self, purpose: &str, secret: &str) -> Result<Key> {
        if self.memory > MOST_MEMORY || self.rounds > MOST_ROUNDS {
            return Err(VaultError::Damaged);
        }
        let read = |text: &str| STANDARD.decode(text).map_err(|_| VaultError::Damaged);
        let own = derived(secret, &read(&self.salt)?, self.memory, self.rounds)?;
        Key::from_bytes(&Zeroizing::new(own.open(purpose, &read(&self.key)?)?))
    }
}

const PHRASE: &str = "keel phrase";
const CODE: &str = "keel code";

fn checked(phrase: &str) -> Result<Zeroizing<String>> {
    let phrase = clean(phrase);
    if phrase.chars().count() < SHORTEST { Err(VaultError::ShortPhrase) } else { Ok(phrase) }
}

impl Keyring {
    /// The code is shown once: nobody can say it again.
    pub fn new(key: &Key, phrase: &str) -> Result<(Self, Code)> {
        let phrase = Lock::new(key, PHRASE, &checked(phrase)?)?;
        let code = Code::new()?;
        Ok((Self { phrase, code: Lock::new(key, CODE, code.text())? }, code))
    }

    pub fn open(&self, phrase: &str) -> Result<Key> {
        self.phrase.open(PHRASE, &clean(phrase))
    }

    pub fn recover(&self, code: &Code) -> Result<Key> {
        self.code.open(CODE, code.text())
    }

    /// With another phrase. What was already sealed stays as it is, and the code still opens it.
    pub fn with_phrase(&self, key: &Key, phrase: &str) -> Result<Self> {
        Ok(Self { phrase: Lock::new(key, PHRASE, &checked(phrase)?)?, code: self.code.clone() })
    }

    pub fn write(&self) -> Result<Vec<u8>> {
        let file = File { format: FORMAT, keyring: self.clone() };
        serde_json::to_vec(&file).map_err(|_| VaultError::Device)
    }

    pub fn read(file: &[u8]) -> Result<Self> {
        let format: Format = serde_json::from_slice(file).map_err(|_| VaultError::Damaged)?;
        if format.format > FORMAT {
            return Err(VaultError::Newer);
        }
        let file: File = serde_json::from_slice(file).map_err(|_| VaultError::Damaged)?;
        Ok(file.keyring)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    const SAID: &str = "tres gatos en el balcón";

    fn is_same(a: &Key, b: &Key) -> bool {
        a.bytes() == b.bytes()
    }

    #[test]
    fn the_phrase_and_the_code_give_the_key_on_another_device() {
        let key = Key::new().unwrap();
        let (keyring, code) = Keyring::new(&key, SAID).unwrap();
        let there = Keyring::read(&keyring.write().unwrap()).unwrap();
        assert!(is_same(&there.open(SAID).unwrap(), &key));
        // Another keyboard writes the accent apart, and a finger leaves spaces.
        assert!(is_same(&there.open(" tres gatos  en el balco\u{301}n ").unwrap(), &key));
        assert_eq!(there.open("tres gatos en el balcon").err(), Some(VaultError::Wrong));
        let typed = Code::read(&code.shown().to_lowercase()).unwrap();
        assert!(is_same(&there.recover(&typed).unwrap(), &key));
        assert_eq!(there.recover(&Code::new().unwrap()).err(), Some(VaultError::Wrong));
    }

    #[test]
    fn another_phrase_closes_the_one_before_but_not_the_code() {
        let key = Key::new().unwrap();
        let (keyring, code) = Keyring::new(&key, SAID).unwrap();
        let changed = keyring.with_phrase(&key, "cinco perros en la terraza").unwrap();
        assert_eq!(changed.open(SAID).err(), Some(VaultError::Wrong));
        assert!(is_same(&changed.open("cinco perros en la terraza").unwrap(), &key));
        assert!(is_same(&changed.recover(&code).unwrap(), &key));
    }

    #[test]
    fn a_short_phrase_is_not_enough() {
        let key = Key::new().unwrap();
        for short in ["", "gatos", "a          b"] {
            assert_eq!(Keyring::new(&key, short).err(), Some(VaultError::ShortPhrase));
        }
    }

    #[test]
    fn a_made_up_file_neither_opens_nor_takes_the_memory() {
        let key = Key::new().unwrap();
        let (mut keyring, _) = Keyring::new(&key, SAID).unwrap();
        keyring.phrase.memory = u32::MAX;
        assert_eq!(keyring.open(SAID).err(), Some(VaultError::Damaged));
        assert_eq!(Keyring::read(b"{}").err(), Some(VaultError::Damaged));
        assert_eq!(Keyring::read(b"{\"format\":2}").err(), Some(VaultError::Newer));
    }
}
