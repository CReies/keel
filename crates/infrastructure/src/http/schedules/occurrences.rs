use crate::{AppState, error::ApiResult, http::JsonBody};
#[cfg(not(feature = "server"))]
use crate::{error::ApiError, sqlite::changes};
use axum::{Json, extract::Path};
use jiff::civil::Date;
use keel_application::{
    Database,
    schedules::{
        ScheduleDetail,
        occurrences::{self, Resolution},
    },
};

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
async fn record(e: &AppState, id: String, date: Date, today: Date, now: i64) -> ApiResult<bool> {
    Ok(e.finances().write(move |c| occurrences::catch_up(c, &id, date, today, now)).await?)
}

/// One that another device already recorded by itself.
#[cfg(not(feature = "server"))]
pub async fn record_again(e: &AppState, id: String, date: Date) -> ApiResult<bool> {
    record(e, id, date, e.clock.today(), e.clock.seconds()).await
}

#[cfg(not(feature = "server"))]
fn automatic(e: &AppState, id: &str, date: Date, at: i64) -> ApiResult<changes::Change> {
    let change = e.db.with(|c| changes::Change::automatic(c, id, &date.to_string(), at));
    change.map_err(|x| ApiError::Internal(x.to_string()))
}

/// Records the automatic ones that arrived, including those of the days Keel was off.
/// Each one goes in its own transaction: one that fails does not hold back the others.
pub async fn catch_up(e: &AppState) -> ApiResult<usize> {
    #[cfg(not(feature = "server"))]
    let at = e.clock.millis();
    let (today, now) = (e.clock.today(), e.clock.seconds());
    let due = e.finances().read(move |c| occurrences::due(c, today)).await?;
    let mut recorded = 0;
    for (id, date) in due {
        let name = id.clone();
        // The one of the other devices has to be the same change.
        #[cfg(not(feature = "server"))]
        changes::doing(Some(automatic(e, &id, date, at)?));
        let done = record(e, id, date, today, now).await;
        #[cfg(not(feature = "server"))]
        changes::doing(None);
        match done {
            Ok(done) => recorded += usize::from(done),
            Err(x) => tracing::error!(schedule = %name, %date, error = %x, "could not record it"),
        }
    }
    Ok(recorded)
}
