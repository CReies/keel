use super::{EVERY, Official};
use crate::{AppState, Hub, db::Db, error::ApiResult};
use jiff::{ToSpan, civil::Date};
use keel_application::{
    Database,
    prices::{PriceFeed, Source, wanted},
};
use std::{collections::BTreeMap, sync::Arc, time::Duration};
use tokio::sync::Notify;

const RETRY: Duration = Duration::from_secs(30 * 60);

/// Asks for the prices when it starts, a few times a day and when something new needs one.
pub async fn watch(h: Hub, price_wanted: Arc<Notify>) {
    loop {
        let wait = match sync(&h.people().await).await {
            Ok(true) => EVERY,
            Ok(false) => RETRY,
            Err(x) => {
                tracing::error!(error = %x, "prices could not be saved");
                RETRY
            }
        };
        tokio::select! {
            () = tokio::time::sleep(wait) => {}
            () = price_wanted.notified() => {}
        }
    }
}

/// Brings what is missing. `false` if a source did not answer. Each source is asked only once, no
/// matter how many people have it, and the question does not say who.
pub async fn sync(people: &[AppState]) -> ApiResult<bool> {
    let Some(first) = people.first() else { return Ok(true) };
    let Some(base) = first.config.prices.clone() else { return Ok(true) };
    let feed = Official(base);
    let now = first.clock.seconds();
    // Prices are published late and corrected: the last days are asked for again.
    let start = first.clock.today().saturating_sub(400.days());
    let mut answered = true;
    let mut sources: BTreeMap<Source, (Date, Vec<(Db, String)>)> = BTreeMap::new();
    for e in people {
        let list = match e.finances().read(move |c| wanted(c, start)).await {
            Ok(list) => list,
            Err(x) => {
                answered = false;
                tracing::error!(error = %x, "what is missing could not be read");
                continue;
            }
        };
        for (name, source, since) in list {
            let (from, places) = sources.entry(source).or_insert((since, vec![]));
            *from = since.min(*from);
            places.push((e.db.clone(), name));
        }
    }
    for (source, (since, places)) in sources {
        let found = feed.quotes(source, since).await;
        if let Err(x) = &found {
            answered = false;
            tracing::warn!(error = %x, "a price source did not answer");
        }
        let found = found.ok().map(Arc::new);
        for (db, name) in places {
            let found = found.clone();
            if let Err(x) =
                Database::write(&db, move |c| c.save_official_prices(&name, found.as_deref(), now))
                    .await
            {
                answered = false;
                tracing::error!(error = %x, "prices could not be saved");
            }
        }
    }
    Ok(answered)
}
