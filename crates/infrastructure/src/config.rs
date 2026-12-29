use std::path::PathBuf;

const PLUGINS: &str = "https://raw.githubusercontent.com/CReies/keel-plugins/published";

/// How the sites of the plugins are asked for their prices.
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum PluginSites {
    Off,
    Direct,
    /// Everything goes to this address, with the name of the site as the first part of the path.
    Through(String),
}

impl PluginSites {
    fn from_text(text: &str) -> Self {
        match text {
            "off" => Self::Off,
            url if url.starts_with("http") => Self::Through(url.trim_end_matches('/').to_owned()),
            _ => Self::Direct,
        }
    }
}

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
    /// Where the rates of the other currencies come from. Empty if they are only typed by hand.
    pub rates: Option<String>,
    /// Where the official list of plugins is. Empty if they are only installed from a file.
    pub plugins: Option<String>,
    pub plugin_sites: PluginSites,
    /// Other addresses to which the assistant may send its requests.
    pub providers: Vec<String>,
    /// Where Discord answers. Empty if its bot is not used.
    pub discord: Option<String>,
    /// Where Telegram answers. Empty if its bot is not used.
    pub telegram: Option<String>,
}

impl Config {
    pub fn from_env() -> Result<Self, String> {
        let read = |key: &str, initial: &str| std::env::var(key).unwrap_or_else(|_| initial.into());
        let port = read("KEEL_PORT", "8080");
        let data = PathBuf::from(read("KEEL_DATA", "data"));
        let prices = Some(read("KEEL_PRICES", "https://www.datos.gov.co/resource"))
            .filter(|url| url.starts_with("http"));
        // Whoever does not want to ask for the prices does not want these either, unless they say so.
        let rates = if prices.is_some() { "https://api.frankfurter.dev" } else { "off" };
        let sites = if prices.is_some() { "on" } else { "off" };
        Ok(Self {
            plugin_sites: PluginSites::from_text(&read("KEEL_PLUGIN_SITES", sites)),
            backups: std::env::var_os("KEEL_BACKUPS")
                .map_or_else(|| data.join("backups"), PathBuf::from),
            data,
            web: read("KEEL_WEB", "web/dist").into(),
            port: port.parse().map_err(|_| format!("KEEL_PORT is not a valid port: {port}"))?,
            prices,
            rates: Some(read("KEEL_RATES", rates))
                .filter(|url| url.starts_with("http"))
                .map(|url| url.trim_end_matches('/').to_owned()),
            plugins: Some(read("KEEL_PLUGINS", PLUGINS))
                .filter(|url| url.starts_with("http"))
                .map(|url| url.trim_end_matches('/').to_owned()),
            providers: read("KEEL_PROVIDERS", "")
                .split_whitespace()
                .map(|url| url.trim_end_matches('/').to_owned())
                .collect(),
            discord: Some(read("KEEL_DISCORD", "https://discord.com/api/v10"))
                .filter(|url| url.starts_with("http")),
            telegram: Some(read("KEEL_TELEGRAM", "https://api.telegram.org"))
                .filter(|url| url.starts_with("http")),
            https: matches!(read("KEEL_HTTPS", "0").as_str(), "1" | "true" | "yes"),
        })
    }
}
