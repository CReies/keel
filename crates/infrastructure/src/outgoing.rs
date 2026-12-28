//! Requests from Keel to other services.

use std::sync::Arc;
use std::time::Duration;
use ureq::typestate::AgentScope;

/// The encryption of every outgoing connection. Lighter to compile than the default one, which
/// is too heavy for small machines.
#[allow(deprecated)]
pub fn provider() -> Arc<rustls::crypto::CryptoProvider> {
    Arc::new(rustls::crypto::ring::default_provider())
}

pub fn tls() -> ureq::tls::TlsConfig {
    ureq::tls::TlsConfig::builder().unversioned_rustls_crypto_provider(provider()).build()
}

/// To send private things: it never follows a redirect, so they go only where they were meant to.
pub fn private_agent(wait: Duration) -> ureq::Agent {
    private_config(wait).build().into()
}

pub fn private_config(wait: Duration) -> ureq::config::ConfigBuilder<AgentScope> {
    ureq::Agent::config_builder()
        .tls_config(tls())
        .timeout_global(Some(wait))
        .user_agent("finance-client")
        .http_status_as_error(false)
        .max_redirects(0)
        .max_redirects_will_error(false)
}
