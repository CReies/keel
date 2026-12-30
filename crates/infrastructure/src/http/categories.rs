use crate::AppState;
use crate::error::ApiResult;
use crate::http::JsonBody;
use axum::{Json, extract::Path};
use keel_application::Database;
use keel_application::categories::{self, Category, CategoryEdit, NewCategory};

pub async fn list(e: AppState) -> ApiResult<Json<Vec<Category>>> {
    Ok(Json(e.finances().read(|s| categories::list(s)).await?))
}

pub async fn create(e: AppState, JsonBody(d): JsonBody<NewCategory>) -> ApiResult<Json<Category>> {
    Ok(Json(e.finances().write(move |s| categories::create(s, &d)).await?))
}

pub async fn edit(
    e: AppState,
    Path(id): Path<String>,
    JsonBody(d): JsonBody<CategoryEdit>,
) -> ApiResult<Json<Category>> {
    let today = e.clock.today();
    Ok(Json(e.finances().write(move |s| categories::edit(s, &id, &d, today)).await?))
}
