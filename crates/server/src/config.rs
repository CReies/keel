use std::path::PathBuf;

#[derive(Debug, Clone)]
pub struct Config {
    pub data: PathBuf,
    /// Backup folder. It should preferably be on another disk.
    pub backups: PathBuf,
    pub web: PathBuf,
    pub port: u16,
    /// Marks the cookie as Secure. Must be on when behind HTTPS.
    pub https: bool,
    /// Where the public prices come from. Empty if they are only typed by hand.
    pub prices: Option<String>,
    /// Other addresses to which the assistant may send its requests.
    pub providers: Vec<String>,
    /// Where Discord answers. Empty if its bot is not used.
    pub discord: Option<String>,
}

impl Config {
    pub fn from_env() -> Result<Self, String> {
        let read = |key: &str, initial: &str| std::env::var(key).unwrap_or_else(|_| initial.into());
        let port = read("KEEL_PORT", "8080");
        let data = PathBuf::from(read("KEEL_DATA", "data"));
        Ok(Self {
            backups: std::env::var_os("KEEL_BACKUPS")
                .map_or_else(|| data.join("backups"), PathBuf::from),
            data,
            web: read("KEEL_WEB", "web/dist").into(),
            port: port.parse().map_err(|_| format!("KEEL_PORT is not a valid port: {port}"))?,
            prices: Some(read("KEEL_PRICES", "https://www.datos.gov.co/resource"))
                .filter(|url| url.starts_with("http")),
            providers: read("KEEL_PROVIDERS", "")
                .split_whitespace()
                .map(|url| url.trim_end_matches('/').to_owned())
                .collect(),
            discord: Some(read("KEEL_DISCORD", "https://discord.com/api/v10"))
                .filter(|url| url.starts_with("http")),
            https: matches!(read("KEEL_HTTPS", "0").as_str(), "1" | "true" | "yes"),
        })
    }
}
