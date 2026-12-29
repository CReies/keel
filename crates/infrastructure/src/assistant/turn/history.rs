use super::*;
use keel_application::assistant::photos::Photo;
use rusqlite::params;
/// What it remembers of a conversation, so that a long one does not cost more and more.
const REMEMBERED: i64 = 30;
const REMEMBERED_TEXT: usize = 24_000;
fn read(c: &Connection, conversation: &str, current: &str) -> ApiResult<Photos> {
    let list = c
        .prepare_cached(
            "SELECT f.file_id, m.id, m.seq > coalesce(
                   (SELECT max(x.seq) FROM proposals p JOIN messages x ON x.id = p.message_id
                    WHERE x.conversation_id = ?1), 0)
                 FROM message_files f JOIN messages m ON m.id = f.message_id
                 WHERE m.conversation_id = ?1 AND (m.status = 'done' OR m.id = ?2)
                 ORDER BY m.id = ?2, m.seq, f.file_id",
        )?
        .query_map([conversation, current], |f| {
            Ok(Photo { file: f.get(0)?, message: f.get(1)?, waiting: f.get(2)? })
        })?
        .collect::<Result<_, _>>()?;
    Ok(Photos { list })
}

/// The last messages before this one, from oldest to newest and starting with the user.
fn history(
    c: &Connection,
    conversation: &str,
    current: &str,
    photos: &Photos,
) -> ApiResult<Vec<Item>> {
    let labels = photos.labels();
    let rows: Vec<(String, String, String, Option<String>)> = c
        .prepare_cached(
            "SELECT id, role, text, attachment FROM messages
             WHERE conversation_id = ?1 AND status = 'done' AND id <> ?2
             ORDER BY seq DESC LIMIT ?3",
        )?
        .query_map(params![conversation, current, REMEMBERED], |f| {
            Ok((f.get(0)?, f.get(1)?, f.get(2)?, f.get(3)?))
        })?
        .collect::<Result<_, _>>()?;
    let mut size = 0;
    let mut items: Vec<_> = rows
        .into_iter()
        .take_while(|(_, _, text, _)| {
            size += text.len();
            size <= REMEMBERED_TEXT
        })
        .map(|(id, role, text, attachment)| {
            let photo = match labels.get(id.as_str()) {
                Some(label) => Some(format!("{label}, which you can no longer see")),
                None if attachment.as_deref() == Some("photo") => {
                    Some("a photo that is no longer available".to_owned())
                }
                None => None,
            };
            if role != "user" {
                Item::Assistant(text)
            } else if let Some(photo) = photo {
                let text = format!("({photo}) {text}");
                Item::User { text: text.trim().to_owned(), photos: vec![] }
            } else {
                Item::User { text, photos: vec![] }
            }
        })
        .collect();
    while matches!(items.last(), Some(Item::Assistant(_))) {
        items.pop();
    }
    items.reverse();
    Ok(items)
}

pub(super) async fn load(e: &AppState, m: &Incoming) -> ApiResult<Context> {
    let state = e.clone();
    let (id, conversation) = (m.id.clone(), m.conversation_id.clone());

    e.db.read(move |c| {
        let now = state.clock.seconds();
        let book = Book::read(&Sqlite(c), state.clock.today())?;
        let mut all = proposals::all(c, &conversation, now)?;
        for p in all.iter_mut().filter(|p| p.view.status == ProposalStatus::Confirmed) {
            // It may have been edited in Movimientos since then.
            if let Some((current, _)) = transactions::as_input(&Sqlite(c), p.transaction_id())? {
                p.view.data = current;
            }
        }
        let photos = read(c, &conversation, &id)?;
        let items = history(c, &conversation, &id, &photos)?;
        let name = keel_application::look::banker_name(&Sqlite(c))?;
        Ok(Context { book, items, open: all, photos, name })
    })
    .await
}
