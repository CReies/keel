use keel_infrastructure::{
    Hub, backups, clock::Clock, config::Config, db::Db, hub, plugins, session, users, web,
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
        Some("reset-password") => reset(config, std::env::args().nth(2)),
        Some("plugin") => plugin(std::env::args_os().skip(2).collect()),
        Some("restore") => {
            let copy = std::env::args_os().nth(2).ok_or("the backup file is missing")?;
            let name = std::env::args().nth(3);
            backups::restore(&config, copy.as_ref(), &Clock::system()?, name.as_deref())?;
            println!("Backup restored. You can start Keel now.");
            Ok(())
        }
        Some(other) => Err(format!(
            "unknown command: {other}. Use: health | reset-password [user] | \
                          restore <file> [user] | plugin check <file.keel> [statement.txt]"
        )
        .into()),
    }
}

const PLUGIN_USE: &str = "use: plugin check <file.keel> [statement.txt]
     plugin check <file.keel> price <CODE> [answer.txt]";

/// For whoever makes a plugin. It touches nothing of this Keel.
fn plugin(args: Vec<std::ffi::OsString>) -> Outcome {
    let args: Vec<&std::ffi::OsStr> = args.iter().map(AsRef::as_ref).collect();
    let said = match &args[..] {
        [action, file] if *action == "check" => plugins::check::run(file.as_ref(), None)?,
        [action, file, price, code, answer @ ..]
            if *action == "check" && *price == "price" && answer.len() < 2 =>
        {
            let code = code.to_str().ok_or("the code is not text")?;
            plugins::check::price(file.as_ref(), code, answer.first().map(|a| a.as_ref()))?
        }
        [action, file, example] if *action == "check" => {
            plugins::check::run(file.as_ref(), Some(example.as_ref()))?
        }
        _ => return Err(PLUGIN_USE.into()),
    };
    print!("{said}");
    Ok(())
}

#[tokio::main(worker_threads = 2)]
async fn serve(config: Config) -> Outcome {
    let filter = EnvFilter::try_from_default_env().unwrap_or_else(|_| "info".into());
    tracing_subscriber::fmt().with_env_filter(filter).init();

    let port = config.port;
    let hub = Hub::open(config, Clock::system()?).await?;
    if let Some(code) = hub.system.write(|c| session::prepare_first_use(c)).await? {
        tracing::info!("First use. Code to create your password: {code}");
    }
    let listener = tokio::net::TcpListener::bind((Ipv4Addr::UNSPECIFIED, port)).await?;
    tracing::info!(port, "Keel is ready");
    hub.start_tasks();
    axum::serve(listener, web::create_app(hub)).with_graceful_shutdown(shutdown_signal()).await?;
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
async fn reset(config: Config, name: Option<String>) -> Outcome {
    let now = Clock::system()?.seconds();
    let db = Db::open_system(&config.data, &hub::system_backups(&config), now)?;
    let (user, code) = db
        .write(move |c| {
            let user = users::by_name(c, name.as_deref())?;
            let code = session::reset(c, &user.id, None)?;
            Ok((user, code))
        })
        .await?;
    println!("Password of {} forgotten. Code to create another: {code}", user.name);
    Ok(())
}
