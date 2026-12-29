//! Where a plugin finds its prices. It never connects: it says which address to ask, and Keel only
//! asks the sites that were seen before installing it.

use super::{MAX_LINE, MAX_NAME, line};
use serde::{Deserialize, Serialize};
use std::collections::HashSet;

const MAX_SITES: usize = 5;
const MAX_URL: usize = 2000;

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct PriceSource {
    /// Names of host, such as `api.example.com`. Always over HTTPS.
    pub sites: Vec<String>,
    /// A code that works, to show how they are written.
    pub example: String,
    /// The one the site asks for, if it does.
    #[serde(default)]
    pub key: Option<SourceKey>,
}

/// Keel puts it in the query. The plugin never sees it.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct SourceKey {
    /// How the site calls it, for whoever types it.
    pub label: String,
    #[serde(rename = "in")]
    pub place: KeyPlace,
    /// Of the parameter or of the header.
    pub name: String,
    /// What goes before it, such as `Bearer `.
    #[serde(default)]
    pub prefix: String,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum KeyPlace {
    Query,
    Header,
}

impl PriceSource {
    pub(super) fn check(&self) -> Result<(), String> {
        if self.sites.is_empty() || self.sites.len() > MAX_SITES {
            return Err(format!("`prices.sites` has between 1 and {MAX_SITES}"));
        }
        if self.sites.iter().collect::<HashSet<_>>().len() != self.sites.len() {
            return Err("`prices.sites` has one twice".into());
        }
        if let Some(bad) = self.sites.iter().find(|s| !is_site(s)) {
            return Err(format!(
                "`{bad}` is not a site: it is written as `api.example.com`, without https nor port"
            ));
        }
        line("prices.example", &self.example, MAX_NAME)?;
        if !is_code(&self.example) {
            return Err("`prices.example` is not a code".into());
        }
        self.key.as_ref().map_or(Ok(()), SourceKey::check)
    }

    /// The site of an address, if it is one of its own.
    pub fn site_of(&self, url: &str) -> Option<&str> {
        let plain = |b: u8| b.is_ascii_graphic() && !matches!(b, b'\\' | b'#');
        if url.len() > MAX_URL || !url.bytes().all(plain) {
            return None;
        }
        let rest = url.strip_prefix("https://")?;
        // A port or a user would not be equal to any site.
        let host = rest.split(['/', '?']).next()?;
        self.sites.iter().map(String::as_str).find(|s| *s == host)
    }
}

impl SourceKey {
    fn check(&self) -> Result<(), String> {
        line("prices.key.label", &self.label, MAX_LINE)?;
        let known = |b: u8| b.is_ascii_alphanumeric() || matches!(b, b'-' | b'_');
        if !(1..=MAX_NAME).contains(&self.name.len()) || !self.name.bytes().all(known) {
            return Err("`prices.key.name` only has letters, numbers, hyphens and `_`".into());
        }
        // Another header could change what the query is.
        let name = self.name.to_ascii_lowercase();
        let of_keys = matches!(name.as_str(), "authorization" | "api-key" | "apikey");
        if self.place == KeyPlace::Header && !of_keys && !name.starts_with("x-") {
            return Err("`prices.key.name` is not a header for keys, such as `X-Api-Key`".into());
        }
        let visible = |b: u8| b.is_ascii_graphic() || b == b' ';
        if self.prefix.len() > MAX_NAME || !self.prefix.bytes().all(visible) {
            return Err("`prices.key.prefix` is not valid".into());
        }
        Ok(())
    }
}

/// How a price is asked for: letters, numbers and what tickers have.
pub fn is_code(code: &str) -> bool {
    let known = |b: u8| b.is_ascii_alphanumeric() || b"-._:^=/".contains(&b);
    (1..=MAX_NAME).contains(&code.len()) && code.bytes().all(known)
}

/// A public name of host. Neither a number of address nor a name of the home network.
fn is_site(host: &str) -> bool {
    const LOCAL: [&str; 9] =
        ["local", "localhost", "internal", "lan", "home", "arpa", "test", "invalid", "corp"];
    let known = |b: u8| b.is_ascii_lowercase() || b.is_ascii_digit() || b == b'-';
    let label = |l: &str| {
        (1..=63).contains(&l.len())
            && l.bytes().all(known)
            && !l.starts_with('-')
            && !l.ends_with('-')
    };
    let last = host.rsplit('.').next().unwrap_or_default();
    host.len() <= 100
        && host.contains('.')
        && host.split('.').all(label)
        && last.starts_with(|c: char| c.is_ascii_lowercase())
        && !LOCAL.contains(&last)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn source() -> PriceSource {
        PriceSource {
            sites: vec!["api.example.com".into()],
            example: "DEMO".into(),
            key: Some(SourceKey {
                label: "Key of Example".into(),
                place: KeyPlace::Query,
                name: "api_token".into(),
                prefix: String::new(),
            }),
        }
    }

    #[test]
    fn a_site_is_a_public_name() {
        assert_eq!(source().check(), Ok(()));
        let long = format!("{}.com", "a".repeat(64));
        for bad in [
            "example",
            "https://example.com",
            "example.com:8443",
            "192.168.0.1",
            "127.1",
            "0x7f.0x1",
            "[::1]",
            "router.lan",
            "nas.local",
            "a.localhost",
            "Example.com",
            "ejémplo.com",
            "example.com.",
            ".example.com",
            "-a.example.com",
            "",
            long.as_str(),
        ] {
            let sites = vec![bad.to_owned()];
            assert!(PriceSource { sites, ..source() }.check().is_err(), "{bad}");
        }
        assert!(PriceSource { sites: vec![], ..source() }.check().is_err());
        let twice = vec!["a.example.com".to_owned(); 2];
        assert!(PriceSource { sites: twice, ..source() }.check().is_err());
    }

    #[test]
    fn only_its_own_sites_are_asked() {
        let s = source();
        for good in ["https://api.example.com/v1/DEMO?from=1", "https://api.example.com"] {
            assert_eq!(s.site_of(good), Some("api.example.com"), "{good}");
        }
        for bad in [
            "http://api.example.com/",
            "https://example.com/",
            "https://api.example.com:8443/",
            "https://me@api.example.com/",
            "https://api.example.com@evil.example/",
            "https://api.example.com.evil.example/",
            "https://evil.example\\@api.example.com/",
            "https://evil.example/https://api.example.com/",
            "https://api.example.com/#x",
            "https://api.example.com/a b",
            "https://API.example.com/",
            "HTTPS://api.example.com/",
            "",
        ] {
            assert_eq!(s.site_of(bad), None, "{bad}");
        }
        assert_eq!(s.site_of(&format!("https://api.example.com/{}", "a".repeat(2000))), None);
    }

    #[test]
    fn a_key_only_goes_where_keys_go() {
        let with = |place, name: &str| {
            let key = SourceKey { place, name: name.into(), ..source().key.unwrap() };
            PriceSource { key: Some(key), ..source() }.check().is_ok()
        };
        assert!(with(KeyPlace::Header, "Authorization") && with(KeyPlace::Header, "X-Api-Key"));
        assert!(!with(KeyPlace::Header, "Host") && !with(KeyPlace::Header, "Cookie"));
        assert!(!with(KeyPlace::Query, "a&b") && !with(KeyPlace::Query, ""));
        let mut s = source();
        s.key.as_mut().unwrap().prefix = "Bearer\r\n".into();
        assert!(s.check().is_err());
    }

    #[test]
    fn a_code_is_the_one_of_a_ticker() {
        for good in ["DEMO", "BRK.B", "ECOPETROL.CB", "^GSPC", "EURUSD=X"] {
            assert!(is_code(good), "{good}");
        }
        for bad in ["", "A B", "A&B", "A?x", "Ñ", "../a\n", &"A".repeat(41)] {
            assert!(!is_code(bad), "{bad}");
        }
    }
}
