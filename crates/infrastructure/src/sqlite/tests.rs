use super::*;
use keel_application::categories::{CategoryKind, add};

/// The same use case is kept, undone by its error or shown without being saved.
#[tokio::test]
async fn only_what_ends_well_and_is_not_a_preview_is_saved() {
    async fn names(db: &impl Database) -> Vec<String> {
        let all = db.read(|s| s.categories()).await.unwrap();
        all.into_iter().map(|c| c.name).filter(|n| n.starts_with("Made up")).collect()
    }
    let dir = tempfile::tempdir().unwrap();
    let db = Db::open(dir.path(), dir.path(), 1).unwrap();
    let db = &db;
    let expense = CategoryKind::Expense;
    let shown = Database::preview(db, move |s| {
        add(s, "Made up 1", expense, None)?;
        Ok(s.categories()?.iter().any(|c| c.name == "Made up 1"))
    });
    assert!(shown.await.unwrap());
    assert!(names(db).await.is_empty());

    let twice = Database::write(db, move |s| {
        add(s, "Made up 2", expense, None)?;
        add(s, "made up 2", expense, None)
    });
    let failure = twice.await.err().unwrap();
    assert!(matches!(failure, AppError::Conflict(ErrorCode::CategoryNameTaken)));
    assert!(names(db).await.is_empty());

    Database::write(db, move |s| add(s, "Made up 3", expense, None)).await.unwrap();
    assert_eq!(names(db).await, ["Made up 3"]);
}
