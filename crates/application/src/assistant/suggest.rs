use super::mask::mask_cards;
use super::photos::Photos;
use super::proposals::{Change, ProposalStatus, Stored};
use super::tools::{Proposed, Told};
use super::turn::{Draft, Turn};
use crate::error::{AppError, AppResult};
use serde_json::json;

/// Checks that Keel would accept it, without saving it, and looks for something like it.
pub(super) async fn propose(
    e: &impl Turn,
    open: &[Stored],
    drafts: &mut Vec<Draft>,
    number: i64,
    mut proposed: Proposed,
    photos: &Photos,
    message: &str,
) -> AppResult<Result<serde_json::Value, String>> {
    let (replaced, change, had) = match correction(e, open, drafts, &mut proposed).await? {
        Ok(correction) => correction,
        Err(why) => return Ok(Err(why)),
    };
    let mut input = proposed.input;
    input.description = mask_cards(&input.description);
    input.note = mask_cards(&input.note);

    let similar = match e.preview(input.clone(), replaced.clone(), change.clone()).await? {
        Ok(list) => list,
        Err(why) => return Ok(Err(why)),
    };
    let twin = drafts.iter().any(|d| {
        let (a, b) = (&d.input, &input);
        (a.kind, a.amount, a.date, &a.account_id, &a.description)
            == (b.kind, b.amount, b.date, &b.account_id, &b.description)
    });
    if twin {
        return Ok(Err("You already proposed exactly this one.".into()));
    }
    let changes_saved = change.is_some();
    let files = photos.choose(proposed.photos.as_deref(), message, had);
    let kept = files.len();
    drafts.push(Draft { number, input, corrects: replaced, change, files });
    Ok(Ok(json!({ "shown_to_the_user": true, "proposal": number,
        "changes_the_saved_one_when_confirmed": changes_saved, "photos_kept_with_it": kept,
        "possible_duplicates": similar })))
}

type Correction = (Option<String>, Option<Change>, Vec<String>);

async fn correction(
    e: &impl Turn,
    open: &[Stored],
    drafts: &mut Vec<Draft>,
    proposed: &mut Proposed,
) -> AppResult<Told<Correction>> {
    let empty = (None, None, vec![]);
    let Some(n) = proposed.corrects else { return Ok(Ok(empty)) };
    if let Some(i) = drafts.iter().position(|d| d.number == n) {
        let d = drafts.remove(i);
        proposed.keep(&d.input);
        return Ok(Ok((d.corrects, d.change, d.files)));
    }
    let Some(p) = open.iter().find(|p| p.number == n) else { return Ok(Ok(empty)) };
    let (mut replaced, mut change, mut had) = empty;
    // One that is neither open nor saved no longer counts: this is simply a new one.
    let is_open = p.view.status == ProposalStatus::Open;
    if is_open {
        proposed.keep(&p.view.data);
        replaced = Some(p.view.id.clone());
        had = p.view.files.iter().map(|f| f.id.clone()).collect();
    }
    if p.view.status == ProposalStatus::Confirmed || (is_open && p.change.is_some()) {
        let transaction_id = p.transaction_id().to_owned();
        let id = transaction_id.clone();
        let current = e.current(id).await;
        let (was, version) = match current {
            Ok(Some(found)) => found,
            Ok(None) => {
                return Ok(Err("It is split among several categories: tell the user to \
                                       edit it in Movimientos."
                    .into()));
            }
            Err(AppError::NotFound(_)) => {
                return Ok(Err("It was deleted. If the user still wants it, propose it \
                                       again without corrects."
                    .into()));
            }
            Err(x) => return Err(x),
        };
        let corrects = match &p.change {
            Some(k) if is_open => k.corrects.clone(),
            _ => p.view.id.clone(),
        };
        if !is_open {
            proposed.keep(&was);
        }
        change = Some(Change { transaction_id, corrects, version });
    }

    Ok(Ok((replaced, change, had)))
}
