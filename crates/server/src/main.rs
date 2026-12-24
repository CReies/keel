use keel_server::schedules::occurrences;
use keel_server::{
    AppState, assistant, backups, clock::Clock, config::Config, db::Db, discord, prices, session,
    web,
};
use std::error::Error;
use std::io::{Read, Write};
use std::net::{Ipv4Addr, SocketAddr, TcpStream};
use std::time::Duration;
use tracing_subscriber::EnvFilter;

type Outcome = Result<(), Box<dyn Error>>;

fn main() -> Outcome {
    let config = Config::from_env()?;
    match std::env::args().nth(1).as_deref() {
        None => serve(config),
        Some("health") => health(config.port),
        Some("reset-password") => reset(config),
        Some("restore") => {
            let copy = std::env::args_os().nth(2).ok_or("the backup file is missing")?;
            backups::restore(&config, copy.as_ref(), &Clock::system()?)?;
            println!("Backup restored. You can start Keel now.");
            Ok(())
        }
        Some(other) => {
            Err(format!("unknown command: {other}. Use: health | reset-password | restore <file>")
                .into())
        }
    }
}

#[tokio::main(worker_threads = 2)]
async fn serve(config: Config) -> Outcome {
    let filter = EnvFilter::try_from_default_env().unwrap_or_else(|_| "info".into());
    tracing_subscriber::fmt().with_env_filter(filter).init();

    let clock = Clock::system()?;
    let db = Db::open(&config.data, clock.seconds())?;
    if let Some(code) = db.write(|c| session::prepare_first_use(c)).await? {
        tracing::info!("First use. Code to create your password: {code}");
    }
    let listener = tokio::net::TcpListener::bind((Ipv4Addr::UNSPECIFIED, config.port)).await?;
    tracing::info!(port = config.port, "Keel is ready");
    let state = AppState::new(config, db, clock);
    tokio::spawn(backups::watch(state.clone()));
    tokio::spawn(occurrences::watch(state.clone()));
    tokio::spawn(prices::watch(state.clone()));
    tokio::spawn(assistant::watch(state.clone()));
    tokio::spawn(discord::watch(state.clone()));
    axum::serve(listener, web::create_app(state)).with_graceful_shutdown(shutdown_signal()).await?;
    Ok(())
}

async fn shutdown_signal() {
    #[cfg(unix)]
    {
        use tokio::signal::unix::{SignalKind, signal};
        if let Ok(mut terminate) = signal(SignalKind::terminate()) {
            tokio::select! {
                _ = terminate.recv() => {}
                _ = tokio::signal::ctrl_c() => {}
            }
            return;
        }
    }
    let _ = tokio::signal::ctrl_c().await;
}

/// Used by Docker: the final image ships no other tools.
fn health(port: u16) -> Outcome {
    let wait = Duration::from_secs(3);
    let mut c = TcpStream::connect_timeout(&SocketAddr::from((Ipv4Addr::LOCALHOST, port)), wait)?;
    c.set_read_timeout(Some(wait))?;
    c.write_all(b"GET /api/health HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n")?;
    let mut r = String::new();
    c.read_to_string(&mut r)?;
    if r.starts_with("HTTP/1.1 200") {
        Ok(())
    } else {
        Err("the server did not answer correctly".into())
    }
}

#[tokio::main(flavor = "current_thread")]
async fn reset(config: Config) -> Outcome {
    let db = Db::open(&config.data, Clock::system()?.seconds())?;
    db.write(|c| session::reset(c)).await?;
    println!("Password forgotten. Restart Keel and look for the new code in the logs.");
    Ok(())
}
