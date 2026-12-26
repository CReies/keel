use super::{
    Goal, GoalBook, GoalData, GoalEdit, GoalKind, GoalReads, GoalSharesInput, GoalWrites, NewGoal,
    Stored, fits, holds_money, one,
};
use crate::accounts;
use crate::error::{AppError, AppResult, ErrorCode};
use crate::input::{check_date, check_id, check_name};
use jiff::civil::Date;
use keel_domain::goals::Share;
use keel_domain::money::MAX_AMOUNT;

pub(super) fn invalid(code: ErrorCode) -> AppError {
    AppError::Invalid(code)
}

pub(super) fn stored(c: &(impl GoalReads + ?Sized), id: &str) -> AppResult<Stored> {
    let mut all = c.goals()?.into_iter();
    all.find(|g| g.id == id).ok_or(AppError::NotFound(ErrorCode::GoalNotFound))
}

/// Open, and as the device last saw it.
fn unchanged(c: &(impl GoalReads + ?Sized), id: &str, version: i64) -> AppResult<Stored> {
    let g = stored(c, id)?;
    if g.closed_on.is_some() {
        return Err(AppError::Conflict(ErrorCode::GoalClosed));
    }
    if g.version == version { Ok(g) } else { Err(AppError::Conflict(ErrorCode::GoalChanged)) }
}

fn check(d: &GoalData) -> AppResult<String> {
    let name = check_name(&d.name)?;
    if let Some(date) = d.deadline {
        check_date(date)?;
    }
    let months_fit = match d.kind {
        GoalKind::Emergency => d.months.is_some_and(|m| (1..=60).contains(&m)),
        GoalKind::Saving => d.months.is_none(),
    };
    if d.target <= 0 || d.target > MAX_AMOUNT || !months_fit {
        return Err(invalid(ErrorCode::InvalidGoal));
    }
    Ok(name)
}

/// More than these are no longer stops.
const MAX_MILESTONES: usize = 12;

/// Replaces the milestones, if they come. Those that no longer fit before the target leave.
fn milestones(d: &GoalData, before: &[i64]) -> AppResult<Vec<i64>> {
    let end = d.months.unwrap_or(d.target);
    let list = match &d.milestones {
        Some(list) => {
            if list.len() > MAX_MILESTONES || list.iter().any(|v| !(1..end).contains(v)) {
                return Err(invalid(ErrorCode::InvalidGoal));
            }
            list.as_slice()
        }
        None => before,
    };

    Ok(list.iter().copied().filter(|v| *v < end).collect())
}

pub fn create(c: &(impl GoalBook + ?Sized), d: NewGoal, today: Date, now: i64) -> AppResult<Goal> {
    let id = check_id(&d.id)?;
    if !c.has_goal(&id)? {
        let name = check(&d.data)?;
        c.insert_goal(&id, &name, &d, now)?;
        c.replace_milestones(&id, &milestones(&d.data, &[])?)?;
    }
    one(c, &id, today)
}

pub fn edit(
    c: &(impl GoalBook + ?Sized),
    id: &str,
    GoalEdit { version, data: d }: GoalEdit,
    today: Date,
) -> AppResult<Goal> {
    let before = unchanged(c, id, version)?;
    let name = check(&d)?;
    c.edit_goal(id, &name, &d)?;
    // Months and amounts are not the same thing.
    let kept = if before.kind == d.kind { before.milestones.as_slice() } else { &[] };
    c.replace_milestones(id, &milestones(&d, kept)?)?;
    one(c, id, today)
}

/// Says where the money of a goal is. An account that does not have enough without a goal rejects
/// it, unless it is asked for less than before: what is short can always be lowered.
pub fn share_out(
    c: &(impl GoalBook + ?Sized),
    id: &str,
    d: GoalSharesInput,
    today: Date,
) -> AppResult<Goal> {
    let goal = unchanged(c, id, d.version)?;
    let all = c.goals()?;
    for (i, s) in d.shares.iter().enumerate() {
        if !s.share.is_valid() || d.shares[..i].iter().any(|x| x.account_id == s.account_id) {
            return Err(invalid(ErrorCode::InvalidGoal));
        }
        let account = accounts::find(c, &s.account_id, today)?;
        if !holds_money(&account) || account.currency != goal.currency {
            return Err(invalid(ErrorCode::InvalidGoal));
        }
        let before = goal.shares.iter().find(|x| x.account_id == s.account_id);
        let lowers = before.is_some_and(|b| match (b.share, s.share) {
            (Share::Amount { amount: old }, Share::Amount { amount }) => amount <= old,
            (Share::Percent { percent: old }, Share::Percent { percent }) => percent <= old,
            // Another way of asking for it may grow later: it has to fit.
            _ => false,
        });
        if !lowers && !fits(&all, id, &account, s.share)? {
            return Err(invalid(ErrorCode::GoalOverAssigned { account: account.name }));
        }
    }

    c.replace_shares(id, &d.shares)?;
    one(c, id, today)
}

/// Its money stays in the accounts, and so does what was bought.
pub fn delete(c: &(impl GoalReads + GoalWrites + ?Sized), id: &str, version: i64) -> AppResult<()> {
    if stored(c, id)?.version != version {
        return Err(AppError::Conflict(ErrorCode::GoalChanged));
    }
    c.remove_goal(id)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn omitted_milestones_keep_only_those_before_the_new_target() {
        let mut d = GoalData {
            name: "Travel".into(),
            kind: GoalKind::Saving,
            target: 100,
            months: None,
            deadline: None,
            milestones: None,
        };
        assert_eq!(milestones(&d, &[50, 100, 150]).unwrap(), [50]);
        d.milestones = Some(vec![100]);
        assert!(matches!(milestones(&d, &[]), Err(AppError::Invalid(ErrorCode::InvalidGoal))));
        d.milestones = Some(vec![]);
        assert!(milestones(&d, &[50]).unwrap().is_empty());
    }
}
