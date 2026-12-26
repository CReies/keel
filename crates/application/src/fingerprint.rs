use sha2::{Digest, Sha256};

/// What stands for a text without telling it.
pub fn fingerprint(text: &str) -> String {
    hex::encode(Sha256::digest(text.as_bytes()))
}
