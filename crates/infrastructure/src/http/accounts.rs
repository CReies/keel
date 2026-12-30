use crate::AppState;
use crate::error::ApiResult;
use crate::http::JsonBody;
use axum::{Json, extract::Path};
use keel_application::Database;
use keel_application::accounts::{self, Account, AccountEdit, NewAccount};

pub async fn list(e: AppState) -> ApiResult<Json<Vec<Account>>> {
    let today = e.clock.today();
    Ok(Json(e.finances().read(move |s| accounts::all(s, today)).await?))
}

pub async fn create(e: AppState, JsonBody(d): JsonBody<NewAccount>) -> ApiResult<Json<Account>> {
    let (today, now) = (e.clock.today(), e.clock.seconds());
    let (account, main) = e
        .finances()
        .write(move |s| Ok((accounts::create(s, d, today, now)?, s.region()?.currency)))
        .await?;
    // The watcher reads through another connection, so wake it only after commit.
    if account.currency != main {
        e.price_wanted.notify_one();
    }
    Ok(Json(account))
}

pub async fn edit(
    e: AppState,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<AccountEdit>,
) -> ApiResult<Json<Account>> {
    let today = e.clock.today();
    Ok(Json(e.finances().write(move |s| accounts::edit(s, &id, &d, today)).await?))
}
