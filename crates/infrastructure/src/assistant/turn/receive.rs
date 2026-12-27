use super::*;
use rusqlite::OptionalExtension;
/// Saves the message. `None` if it was already there and there is nothing left to do.
pub async fn receive(e: &AppState, mut m: Incoming) -> ApiResult<Option<Incoming>> {
    m.text = mask_cards(m.text.trim());
    let attachment = match (m.photos.len(), &m.voice) {
        (0, None) => None,
        (1..=MAX_PHOTOS, None) => Some(Attachment::Photo),
        (0..=MAX_PHOTOS, Some(_)) => Some(Attachment::Voice),
        _ => return Err(ApiError::Invalid(ErrorCode::InvalidData)),
    };
    if m.text.chars().count() > MAX_TEXT {
        return Err(ApiError::Invalid(ErrorCode::TextTooLong));
    }
    let state = e.clone();
    e.db.write(move |c| {
        let now = state.clock.seconds();
        let prior: Option<(String, String, String, Option<String>)> = c
            .query_row(
                "SELECT conversation_id, status, text, attachment FROM messages WHERE id = ?1",
                [&m.id],
                |f| Ok((f.get(0)?, f.get(1)?, f.get(2)?, f.get(3)?)),
            )
            .optional()?;
        if let Some((conversation, status, text, had)) = &prior {
            if *conversation != m.conversation_id {
                return Err(ApiError::Invalid(ErrorCode::InvalidId));
            }
            if status != "failed" {
                return Ok(None);
            }
            restore_media(c,&mut m,text,had.as_deref())?;
        }
        if m.text.is_empty() && m.photos.is_empty() && m.voice.is_none() {
            return Err(ApiError::Invalid(ErrorCode::InvalidData));
        }
        let active = settings::ready(c, &state)?;
        if !m.photos.is_empty() && !active.reads_images {
            return Err(ApiError::Invalid(ErrorCode::AssistantNoPhotos));
        }
        if m.voice.is_some() && active.voice.is_none() {
            return Err(ApiError::Invalid(ErrorCode::AssistantNoVoice));
        }
        let busy = c
            .prepare_cached("SELECT 1 FROM messages WHERE conversation_id = ?1 AND status = 'pending'")?
            .exists([&m.conversation_id])?;
        if busy {
            return Err(ApiError::Conflict(ErrorCode::AssistantBusy));
        }
        c.execute(
            "INSERT INTO conversations (id, title, created_at, updated_at) VALUES (?1, ?2, ?3, ?3)
             ON CONFLICT DO UPDATE SET updated_at = excluded.updated_at",
            params![m.conversation_id, title(&m.text, attachment), now],
        )?;
        if prior.is_some() {
            c.execute(
                "UPDATE messages SET status = 'pending', error = NULL, text = ?2 WHERE id = ?1",
                [&m.id, &m.text],
            )?;
        } else {
            c.execute(
                "INSERT INTO messages (id, conversation_id, role, text, attachment, status, created_at)
                 VALUES (?1, ?2, 'user', ?3, ?4, 'pending', ?5)",
                params![m.id, m.conversation_id, m.text, attachment.map(Attachment::code), now],
            )?;
        }
        if files::of(c, Owner::Message, &m.id)?.is_empty() {
            let today = state.clock.today();
            for photo in &m.photos {
                let id = Uuid::now_v7().to_string();
                let name = format!("Foto {today}.{}", photo.extension());
                files::keep(c, &id, &name, &photo.bytes, now)?;
                files::link(c, Owner::Message, &m.id, &id)?;
            }
        }
        Ok(Some(m))
    })
    .await
}

pub(super) fn title(text: &str, attachment: Option<Attachment>) -> String {
    let line = text.lines().next().unwrap_or_default();
    let short: String = line.chars().take(60).collect();
    match attachment {
        _ if !short.is_empty() => short,
        Some(Attachment::Voice) => "Nota de voz".into(),
        _ => "Foto".into(),
    }
}

fn restore_media(c: &Connection, m: &mut Incoming, text: &str, had: Option<&str>) -> ApiResult<()> {
    // Its photos were kept, and a recording that was already understood is not needed again.
    let kept = files::of(c, Owner::Message, &m.id)?;
    if !kept.is_empty() {
        m.photos = vec![];
        for f in &kept {
            m.photos.extend(Media::image(files::content(c, &f.id)?));
        }
    }
    if m.voice.is_none() {
        text.clone_into(&mut m.text);
        let missing = match had {
            Some("photo") => m.photos.is_empty(),
            Some(_) => m.text.is_empty(),
            None => false,
        };
        if missing {
            return Err(ApiError::Invalid(ErrorCode::MissingFile));
        }
    }

    Ok(())
}
