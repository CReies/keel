//! The models that run in the network of whoever has Keel: they need no key and cost nothing.

use super::credentials::origin;
use crate::error::{AppError, AppResult, ErrorCode};
use std::net::Ipv4Addr;

pub const MAX_SERVICES: usize = 10;

/// Names that are only known inside a network.
const SUFFIXES: [&str; 6] = [".local", ".lan", ".home", ".internal", ".home.arpa", ".ts.net"];

/// Whether an address stays in the network, so that what is sent to it does not go out.
pub fn is_local(url: &str) -> bool {
    let Some(origin) = origin(url) else { return false };
    let Some((scheme, host)) = origin.split_once("://") else { return false };
    let host = host.split(':').next().unwrap_or_default();
    if !matches!(scheme, "http" | "https") {
        return false;
    }
    if let Ok(ip) = host.parse::<Ipv4Addr>() {
        let [a, b, ..] = ip.octets();
        // The last ones are those of the private networks between machines, like Tailscale.
        return ip.is_loopback() || ip.is_private() || (a == 100 && (64..128).contains(&b));
    }
    // An address can also be written as a single number.
    let last = host.rsplit('.').next().unwrap_or_default();
    last.starts_with(|c: char| c.is_ascii_alphabetic())
        && (!host.contains('.') || SUFFIXES.iter().any(|s| host.ends_with(s)))
}

/// The address of a model that the administrator adds, ready to be asked.
pub fn check_service(url: &str) -> AppResult<String> {
    let url = url.trim().trim_end_matches('/');
    let plain = !url.contains(['?', '#', '\\', '@']) && !url.contains("..");
    if !is_local(url) || !plain || url.len() > 200 {
        return Err(AppError::Invalid(ErrorCode::ServiceNotLocal));
    }
    let bare = url.split_once("://").is_some_and(|(_, rest)| !rest.contains('/'));
    // All of them answer there; whoever copies the address of the server leaves it out.
    Ok(if bare { format!("{url}/v1") } else { url.to_owned() })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn knows_what_stays_in_the_network() {
        for url in [
            "http://127.0.0.1:11434",
            "http://192.168.1.5:11434/v1",
            "http://172.20.0.1",
            "http://100.100.1.2:8000",
            "http://ollama:11434",
            "http://localhost:1234/v1",
            "https://models.home.arpa",
            "HTTP://Server.LOCAL:8080",
        ] {
            assert!(is_local(url), "{url}");
        }
        for url in [
            "https://api.openai.com/v1",
            "http://8.8.8.8",
            "http://169.254.169.254",
            "http://134744072",
            "http://0x08080808",
            "http://local.example.com",
            "http://192.168.1.5.example.com",
            "ftp://192.168.1.5",
            "192.168.1.5",
            "",
        ] {
            assert!(!is_local(url), "{url}");
        }
    }

    #[test]
    fn completes_the_address_of_a_server() {
        assert_eq!(check_service(" http://10.0.0.2:11434/ ").unwrap(), "http://10.0.0.2:11434/v1");
        assert_eq!(check_service("http://ollama/api").unwrap(), "http://ollama/api");
        for bad in ["https://api.openai.com/v1", "http://ollama/v1?x=1", "http://a@ollama/v1"] {
            assert!(check_service(bad).is_err(), "{bad}");
        }
    }
}
