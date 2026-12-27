use crate::{AppState, Hub, error::ApiResult, web::JsonBody};
use axum::{Json, extract::Path};
use jiff::civil::Date;
use keel_application::{
    Database,
    schedules::{
        ScheduleDetail,
        occurrences::{self, Resolution},
    },
};
use std::time::Duration;
pub async fn resolve(
    e: AppState,
    Path((id, date)): Path<(String, Date)>,
    JsonBody(r): JsonBody<Resolution>,
) -> ApiResult<Json<ScheduleDetail>> {
    let (today, now, edited) = (e.clock.today(), e.clock.seconds(), id.clone());
    e.finances().write(move |c| occurrences::answer(c, &id, date, &r, today, now)).await?;
    super::show(e, Path(edited)).await
}

pub async fn reopen(
    e: AppState,
    Path((id, date)): Path<(String, Date)>,
) -> ApiResult<Json<ScheduleDetail>> {
    let (today, now, edited) = (e.clock.today(), e.clock.seconds(), id.clone());
    e.finances().write(move |c| occurrences::reopen(c, &id, date, today, now)).await?;
    super::refreshed(e, edited).await
}
/// Records the automatic ones that arrived, including those of the days Keel was off.
/// Each one goes in its own transaction: one that fails does not hold back the others.
pub async fn catch_up(e: &AppState) -> ApiResult<usize> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    let due = e.finances().read(move |c| occurrences::due(c, today)).await?;
    let mut recorded = 0;
    for (id, date) in due {
        let name = id.clone();
        let done =
            e.finances().write(move |c| occurrences::catch_up(c, &id, date, today, now)).await;
        match done {
            Ok(done) => recorded += usize::from(done),
            Err(x) => tracing::error!(schedule = %name, %date, error = %x, "could not record it"),
        }
    }
    Ok(recorded)
}

/// Checks at startup and every few minutes, so nothing depends on the machine being on at midnight.
pub async fn watch(h: Hub) {
    loop {
        for e in h.people().await {
            match catch_up(&e).await {
                Ok(0) => {}
                Ok(n) => tracing::info!(n, "scheduled transactions recorded"),
                Err(x) => tracing::error!(error = %x, "scheduled transactions failed"),
            }
        }
        tokio::time::sleep(Duration::from_secs(5 * 60)).await;
    }
}
