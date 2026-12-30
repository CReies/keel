//! The recovery code: for whoever forgets the phrase. Random, to be written on paper and read back.

use crate::{Result, VaultError, random};
use zeroize::Zeroizing;

/// Without the letters that look like another one: I, L, O and U.
const LETTERS: &[u8; 32] = b"0123456789ABCDEFGHJKMNPQRSTVWXYZ";
const LENGTH: usize = 32;
const GROUP: usize = 4;

/// 160 random bits.
pub struct Code(Zeroizing<String>);

impl Code {
    pub fn new() -> Result<Self> {
        let bytes = Zeroizing::new(random::<LENGTH>()?);
        // 32 letters: each byte chooses one without favoring any.
        let letters = bytes.iter().map(|b| char::from(LETTERS[usize::from(b % 32)]));
        Ok(Self(Zeroizing::new(letters.collect())))
    }

    /// As someone typed it: in lowercase, without the hyphens or with a letter for the number that looks like it.
    pub fn read(typed: &str) -> Result<Self> {
        let clean: String = typed
            .chars()
            .filter(|c| !c.is_whitespace() && !matches!(c, '-' | '–' | '—'))
            .map(|c| match c.to_ascii_uppercase() {
                'O' => '0',
                'I' | 'L' => '1',
                c => c,
            })
            .collect();
        let clean = Zeroizing::new(clean);
        let is_code = clean.len() == LENGTH && clean.bytes().all(|b| LETTERS.contains(&b));
        if is_code { Ok(Self(clean)) } else { Err(VaultError::Wrong) }
    }

    /// In groups, to be copied without getting lost.
    pub fn shown(&self) -> String {
        let letters: Vec<char> = self.0.chars().collect();
        letters.chunks(GROUP).map(String::from_iter).collect::<Vec<_>>().join("-")
    }

    pub(crate) fn text(&self) -> &str {
        &self.0
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn is_read_as_people_type_it() {
        let code = Code::new().unwrap();
        let shown = code.shown();
        assert_eq!(shown.len(), 39);
        assert_ne!(shown, Code::new().unwrap().shown());
        let spaced = shown.to_lowercase().replace('-', " ");
        let confused = shown.replace('0', "o").replace('1', "l");
        for typed in [&shown, &spaced, &confused] {
            assert_eq!(Code::read(typed).unwrap().text(), code.text());
        }
        assert!(Code::read(&shown[..38]).is_err());
        assert!(Code::read(&shown.replace(&shown[..1], "U")).is_err());
        assert!(Code::read("").is_err());
    }
}
