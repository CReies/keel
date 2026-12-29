use super::{EVERY, Feed};
use crate::{AppState, Hub, db::Db, error::ApiResult};
use jiff::{ToSpan, civil::Date};
use keel_application::{
    Database,
    prices::{PriceFeed, Source, Target, Wanted, wanted},
};
use std::{collections::BTreeMap, sync::Arc, time::Duration};
use tokio::sync::Notify;

const RETRY: Duration = Duration::from_secs(30 * 60);

/// Asks for the prices when it starts, a few times a day and when something new needs one.
pub async fn watch(h: Hub, price_wanted: Arc<Notify>) {
    loop {
        let wait = match sync(&h.people().await, false).await {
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
/// matter how many people have it, and the question does not say who. With `all`, also what was
/// brought a while ago.
pub async fn sync(people: &[AppState], all: bool) -> ApiResult<bool> {
    let Some(first) = people.first() else { return Ok(true) };
    let feed = Feed::of(first);
    let now = first.clock.seconds();
    // Prices are published late and corrected: the last days are asked for again.
    let start = first.clock.today().saturating_sub(400.days());
    let mut answered = true;
    let mut sources: BTreeMap<Source, (Date, Vec<(Db, Target)>)> = BTreeMap::new();
    for e in people {
        let list = match e.finances().read(move |c| wanted(c, start)).await {
            Ok(list) => list,
            Err(x) => {
                answered = false;
                tracing::error!(error = %x, "what is missing could not be read");
                continue;
            }
        };
        let due = |w: &Wanted| feed.has(&w.source) && (all || !w.is_recent(now));
        for w in list.into_iter().filter(due) {
            let (from, places) = sources.entry(w.source).or_insert((w.since, vec![]));
            *from = w.since.min(*from);
            places.push((e.db.clone(), w.target));
        }
    }
    for (source, (since, places)) in sources {
        // The free sites count how many times they are asked: a wrong code waits like the rest.
        let retries = all || !matches!(source, Source::Quote { .. });
        let found = feed.quotes(source, since).await;
        if let Err(x) = &found {
            answered &= !retries;
            tracing::warn!(error = %x, "a price source did not answer");
        }
        let found = found.ok().map(Arc::new);
        for (db, target) in places {
            let found = found.as_deref().map(|quotes| target.fit(quotes));
            if let Err(x) =
                Database::write(&db, move |c| c.save_official_prices(&target, found.as_ref(), now))
                    .await
            {
                answered = false;
                tracing::error!(error = %x, "prices could not be saved");
            }
        }
    }
    Ok(answered)
}
