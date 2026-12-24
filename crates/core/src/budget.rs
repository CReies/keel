//! Budgets by category. The one of a subcategory is part of the one of its parent.

use std::collections::HashMap;

/// A category with what can be spent in it, if there is a limit, and what was spent.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Line {
    pub id: String,
    pub parent: Option<String>,
    pub limit: Option<i64>,
    /// Only its own. A parent does not include its subcategories here.
    pub spent: i64,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Budgeted {
    pub id: String,
    pub limit: i64,
    /// With its subcategories.
    pub spent: i64,
    /// It is inside the budget of its parent: it does not add to the total.
    pub inside: bool,
}

#[derive(Debug, Default, PartialEq, Eq)]
pub struct Plan {
    pub lines: Vec<Budgeted>,
    /// Each peso once, even if a category and its subcategories have a budget.
    pub limit: i64,
    pub spent: i64,
    /// Spent where there is no budget.
    pub outside: i64,
}

pub fn plan(lines: &[Line]) -> Plan {
    let limited: HashMap<&str, i64> =
        lines.iter().filter_map(|l| Some((l.id.as_str(), l.limit?))).collect();
    let within = |l: &Line| l.parent.as_deref().is_some_and(|p| limited.contains_key(p));
    let mut plan = Plan::default();
    for l in lines {
        if let Some(limit) = l.limit {
            let children = lines.iter().filter(|x| x.parent.as_deref() == Some(&l.id));
            let spent = children.fold(l.spent, |sum, x| sum.saturating_add(x.spent));
            let inside = within(l);
            if !inside {
                plan.limit = plan.limit.saturating_add(limit);
                plan.spent = plan.spent.saturating_add(spent);
            }
            plan.lines.push(Budgeted { id: l.id.clone(), limit, spent, inside });
        } else if !within(l) {
            plan.outside = plan.outside.saturating_add(l.spent);
        }
    }
    plan
}

/// Whether the subcategories fit in the budget of their parent.
pub fn fits(lines: &[Line]) -> bool {
    lines.iter().all(|l| {
        let children = lines.iter().filter(|x| x.parent.as_deref() == Some(&l.id));
        let inside: i128 = children.filter_map(|x| x.limit).map(i128::from).sum();
        l.limit.is_none_or(|limit| inside <= limit.into())
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    fn line(id: &str, parent: Option<&str>, limit: Option<i64>, spent: i64) -> Line {
        Line { id: id.into(), parent: parent.map(Into::into), limit, spent }
    }

    #[test]
    fn a_subcategory_is_not_counted_twice() {
        let lines = [
            line("daily", None, Some(1_000), 50),
            line("market", Some("daily"), Some(600), 400),
            line("taxi", Some("daily"), None, 100),
            line("home", None, None, 30),
            line("power", Some("home"), Some(200), 250),
            line("water", Some("home"), None, 20),
        ];
        let p = plan(&lines);
        let of = |id: &str| p.lines.iter().find(|l| l.id == id).unwrap();
        assert_eq!((of("daily").spent, of("daily").inside), (550, false));
        assert_eq!((of("market").spent, of("market").inside), (400, true));
        assert_eq!((of("power").spent, of("power").inside), (250, false));
        assert_eq!((p.limit, p.spent, p.outside), (1_200, 800, 50));
        // Everything spent is in one place or the other.
        assert_eq!(p.spent + p.outside, lines.iter().map(|l| l.spent).sum::<i64>());
    }

    #[test]
    fn subcategories_must_fit_in_their_parent() {
        let mut lines = [
            line("daily", None, Some(1_000), 0),
            line("market", Some("daily"), Some(600), 0),
            line("taxi", Some("daily"), Some(400), 0),
        ];
        assert!(fits(&lines));
        lines[2].limit = Some(401);
        assert!(!fits(&lines));
        lines[0].limit = None;
        assert!(fits(&lines));
    }
}
