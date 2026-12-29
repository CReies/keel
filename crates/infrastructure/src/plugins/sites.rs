//! Asks the site of a plugin. Whoever makes a plugin chooses the name of the site, so nothing of the
//! home network can be behind it.

use crate::config::PluginSites;
use crate::outgoing;
use keel_domain::plugins::prices::{KeyPlace, SourceKey};
use std::net::{IpAddr, Ipv4Addr, Ipv6Addr};
use std::sync::LazyLock;
use std::time::Duration;
use ureq::unversioned::resolver::{DefaultResolver, ResolvedSocketAddrs, Resolver};
use ureq::unversioned::transport::{DefaultConnector, NextTimeout};

const WAIT: Duration = Duration::from_secs(25);
const MAX_ANSWER: u64 = 4 * 1024 * 1024;

/// Only connects to public addresses. The one it checks is the one it connects to.
#[derive(Debug, Default)]
struct PublicOnly(DefaultResolver);

impl Resolver for PublicOnly {
    fn resolve(
        &self,
        uri: &ureq::http::Uri,
        config: &ureq::config::Config,
        timeout: NextTimeout,
    ) -> Result<ResolvedSocketAddrs, ureq::Error> {
        let found = self.0.resolve(uri, config, timeout)?;
        let mut public = self.empty();
        for address in found.iter().filter(|a| is_public(a.ip())) {
            public.push(*address);
        }
        if public.is_empty() { Err(ureq::Error::HostNotFound) } else { Ok(public) }
    }
}

static DIRECT: LazyLock<ureq::Agent> = LazyLock::new(|| {
    // A proxy would resolve the name by itself.
    let config = outgoing::private_config(WAIT).proxy(None).https_only(true).build();
    ureq::Agent::with_parts(config, DefaultConnector::default(), PublicOnly::default())
});

/// For the address that the administrator chose.
static CHOSEN: LazyLock<ureq::Agent> = LazyLock::new(|| outgoing::private_agent(WAIT));

fn is_public(ip: IpAddr) -> bool {
    match ip {
        IpAddr::V4(ip) => is_public_v4(ip),
        IpAddr::V6(ip) => is_public_v6(ip),
    }
}

/// https://www.iana.org/assignments/iana-ipv4-special-registry
fn is_public_v4(ip: Ipv4Addr) -> bool {
    let [a, b, c, _] = ip.octets();
    let reserved = matches!(
        (a, b, c),
        (0 | 10 | 127 | 224..=255, _, _)
            | (100, 64..=127, _)
            | (169, 254, _)
            | (172, 16..=31, _)
            | (192, 168, _)
            | (192, 0, 0 | 2)
            | (192, 88, 99)
            | (198, 18..=19, _)
            | (198, 51, 100)
            | (203, 0, 113)
    );
    !reserved
}

/// https://www.iana.org/assignments/iana-ipv6-special-registry
fn is_public_v6(ip: Ipv6Addr) -> bool {
    let inside = |high: u16, low: u16| {
        let ([a, b], [c, d]) = (high.to_be_bytes(), low.to_be_bytes());
        is_public_v4(Ipv4Addr::new(a, b, c, d))
    };
    match ip.segments() {
        // An IPv4 address written as IPv6, or behind a network that only has IPv6.
        [0, 0, 0, 0, 0, 0xffff, high, low] | [0x64, 0xff9b, 0, 0, 0, 0, high, low] => {
            inside(high, low)
        }
        [0x2002, high, low, ..] => inside(high, low),
        // Tunnels, tests and documentation.
        [0x2001, 0..=0x01ff | 0x0db8, ..] | [0x3fff, 0..=0x0fff, ..] => false,
        [first, ..] => first & 0xe000 == 0x2000,
    }
}

/// Why there was no answer. The address is never said: it may have the key.
#[derive(Debug, PartialEq, Eq)]
pub enum Silence {
    /// The administrator does not want any to be asked.
    Off,
    Status(u16),
    Unreachable(&'static str),
}

/// `url` already is of one of the sites of the plugin.
pub fn ask(
    sites: &PluginSites,
    url: &str,
    key: Option<(&SourceKey, &str)>,
) -> Result<Vec<u8>, Silence> {
    let mut request = match sites {
        PluginSites::Off => return Err(Silence::Off),
        PluginSites::Direct => DIRECT.get(url),
        PluginSites::Through(base) => {
            CHOSEN.get(format!("{base}/{}", url.trim_start_matches("https://")))
        }
    };
    if let Some((place, key)) = key {
        let value = format!("{}{key}", place.prefix);
        request = match place.place {
            KeyPlace::Query => request.query(&place.name, value),
            KeyPlace::Header => request.header(&place.name, value),
        };
    }
    let mut answer = request.call().map_err(|e| Silence::Unreachable(reason(&e)))?;
    if !answer.status().is_success() {
        return Err(Silence::Status(answer.status().as_u16()));
    }
    let body = answer.body_mut().with_config().limit(MAX_ANSWER).read_to_vec();
    let body = body.map_err(|e| Silence::Unreachable(reason(&e)))?;
    Ok(match key {
        Some((_, key)) => without(body, key.as_bytes()),
        None => body,
    })
}

fn reason(e: &ureq::Error) -> &'static str {
    match e {
        ureq::Error::HostNotFound => "there is no public address with that name",
        ureq::Error::Timeout(_) => "it took too long",
        ureq::Error::BodyExceedsLimit(_) => "the answer is too large",
        _ => "it could not connect",
    }
}

/// Some sites repeat the key in what they answer, and the plugin reads that.
fn without(body: Vec<u8>, key: &[u8]) -> Vec<u8> {
    if key.is_empty() || !body.windows(key.len()).any(|w| w == key) {
        return body;
    }
    let mut clean = Vec::with_capacity(body.len());
    let mut rest = &body[..];
    while let Some(first) = rest.first() {
        if let Some(after) = rest.strip_prefix(key) {
            rest = after;
        } else {
            clean.push(*first);
            rest = &rest[1..];
        }
    }
    clean
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn nothing_of_the_home_network_is_public() {
        for private in [
            "127.0.0.1",
            "10.0.0.1",
            "192.168.1.1",
            "172.20.0.2",
            "169.254.169.254",
            "100.64.0.1",
            "0.0.0.0",
            "224.0.0.1",
            "255.255.255.255",
            "::1",
            "::",
            "fe80::1",
            "fd00::1",
            "ff02::1",
            "::ffff:192.168.1.1",
            "64:ff9b::10.0.0.1",
            "2002:c0a8:0101::1",
            "2001:db8::1",
            "2001::1",
        ] {
            assert!(!is_public(private.parse().unwrap()), "{private}");
        }
        for public in [
            "1.1.1.1",
            "172.32.0.1",
            "100.128.0.1",
            "2606:4700::1111",
            "::ffff:1.1.1.1",
            "64:ff9b::101:101",
        ] {
            assert!(is_public(public.parse().unwrap()), "{public}");
        }
    }

    #[test]
    fn a_name_of_this_machine_is_not_asked() {
        let asked = ask(&PluginSites::Direct, "https://localhost/x", None);
        assert_eq!(asked, Err(Silence::Unreachable("there is no public address with that name")));
        assert_eq!(ask(&PluginSites::Off, "https://api.example.com/", None), Err(Silence::Off));
    }

    #[test]
    fn the_key_does_not_reach_the_plugin() {
        assert_eq!(without(b"a KEY b KEYKEY".to_vec(), b"KEY"), b"a  b ");
        assert_eq!(without(b"nothing".to_vec(), b"KEY"), b"nothing");
    }
}
