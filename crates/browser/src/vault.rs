//! The door to `keel-vault`: what goes out of the device goes out sealed.

use keel_vault::{Code, Key, Keyring, VaultError};
use wasm_bindgen::prelude::*;

/// One word, that the page turns into a sentence.
fn why(e: VaultError) -> JsError {
    JsError::new(match e {
        VaultError::Wrong => "wrong",
        VaultError::Damaged => "damaged",
        VaultError::Newer => "newer",
        VaultError::ShortPhrase => "short",
        VaultError::Device => "device",
    })
}

/// Already open: it seals and opens the files of a person.
#[wasm_bindgen]
pub struct Vault(Key);

/// What there is after closing it for the first time.
#[wasm_bindgen]
pub struct NewVault {
    key: Key,
    /// The file that the other devices need, besides the phrase.
    #[wasm_bindgen(getter_with_clone)]
    pub keyring: Vec<u8>,
    /// To be shown once.
    #[wasm_bindgen(getter_with_clone)]
    pub code: String,
}

#[wasm_bindgen]
impl NewVault {
    pub fn vault(&self) -> Vault {
        Vault(self.key.clone())
    }
}

#[wasm_bindgen]
impl Vault {
    pub fn create(phrase: &str) -> Result<NewVault, JsError> {
        let key = Key::new().map_err(why)?;
        let (keyring, code) = Keyring::new(&key, phrase).map_err(why)?;
        Ok(NewVault { key, keyring: keyring.write().map_err(why)?, code: code.shown() })
    }

    pub fn unlock(keyring: &[u8], phrase: &str) -> Result<Vault, JsError> {
        Keyring::read(keyring).and_then(|k| k.open(phrase)).map(Vault).map_err(why)
    }

    pub fn recover(keyring: &[u8], code: &str) -> Result<Vault, JsError> {
        let code = Code::read(code).map_err(why)?;
        Keyring::read(keyring).and_then(|k| k.recover(&code)).map(Vault).map_err(why)
    }

    /// The one that this device kept, to not ask for the phrase every time.
    pub fn kept(key: &[u8]) -> Result<Vault, JsError> {
        Key::from_bytes(key).map(Vault).map_err(why)
    }

    /// Only to be kept in this device.
    pub fn key(&self) -> Vec<u8> {
        self.0.bytes().to_vec()
    }

    /// The same keyring with another phrase. The recovery code stays.
    pub fn rephrase(&self, keyring: &[u8], phrase: &str) -> Result<Vec<u8>, JsError> {
        let keyring = Keyring::read(keyring).map_err(why)?;
        keyring.with_phrase(&self.0, phrase).and_then(|k| k.write()).map_err(why)
    }

    pub fn seal(&self, name: &str, data: &[u8]) -> Result<Vec<u8>, JsError> {
        self.0.seal(name, data).map_err(why)
    }

    pub fn open(&self, name: &str, file: &[u8]) -> Result<Vec<u8>, JsError> {
        self.0.open(name, file).map_err(why)
    }
}
