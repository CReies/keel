//! What is told of a proposal. Each service shows it in its own way.

use crate::assistant::{Book, ProposalStatus, ProposalView};
use keel_domain::cards::CardNature;
use keel_domain::transactions::TransactionKind;

/// Before what may be the same thing.
pub const REPEATED: &str = "Puede estar repetido.";
pub const REPEATED_WHY: &str = "Mismo monto y misma cuenta:";

pub struct Button {
    pub label: &'static str,
    /// What comes back when it is pressed.
    pub data: String,
}

pub struct Card {
    pub title: String,
    pub lines: Vec<(String, String)>,
    /// What may be the same thing.
    pub similar: Vec<String>,
    pub status: &'static str,
    pub color: u32,
    /// The first one of an open proposal is the one that confirms it.
    pub buttons: Vec<Button>,
}

pub fn card(book: &Book, p: &ProposalView) -> Card {
    let d = &p.data;
    let language = book.language;
    let say = |text: &'static str| language.say(text);
    let currency = |id: &str| {
        book.accounts.iter().find(|a| a.id == id).map_or(book.region.currency, |a| a.currency)
    };
    let nature = d.card.as_ref().map(|k| k.nature);
    let kind = match (d.kind, nature) {
        (TransactionKind::Transfer, Some(CardNature::Payment)) => say("Pago de tarjeta"),
        (TransactionKind::Transfer, _) => say("Transferencia"),
        _ if d.amount < 0 => say("Devolución"),
        (TransactionKind::Income, _) => say("Ingreso"),
        _ => say("Gasto"),
    };
    let mut lines = vec![];
    let mut line = |name: &str, value: &str| lines.push((name.to_owned(), value.to_owned()));
    if !d.description.is_empty() {
        line(say("Descripción"), &d.description);
    }
    let account = book.account_name(&d.account_id);
    if let Some(to) = &d.to_account_id {
        line(say("Desde"), account);
        let arrives = d
            .to_amount
            .map(|a| language.say_with(", llegan {}", &book.region.money(a, currency(to))));
        line(say("Hacia"), &format!("{}{}", book.account_name(to), arrives.unwrap_or_default()));
    } else {
        line(say("Cuenta"), account);
        line(say("Categoría"), &book.category_path(d.category_id.as_deref()));
    }
    let today = if d.date == book.today { format!(" {}", say("(hoy)")) } else { String::new() };
    line(say("Fecha"), &format!("{}{today}", d.date.strftime("%d/%m/%Y")));
    if let Some(k) = &d.card
        && matches!(k.nature, CardNature::Purchase | CardNature::Advance)
    {
        let interest = match (k.installments, k.with_interest) {
            (1, _) => "",
            (_, true) => say(", con interés"),
            _ => say(", sin interés"),
        };
        line(say("Cuotas"), &format!("{}{interest}", k.installments));
    }
    if d.charges_gmf {
        line(book.region.tax.as_ref().map_or(say("Impuesto"), |t| &t.name), say("se suma"));
    }
    if !d.note.is_empty() {
        line(say("Nota"), &d.note);
    }
    if !p.files.is_empty() {
        line(say("Fotos"), &p.files.len().to_string());
    }
    let similar = p.similar.iter().map(|s| {
        let name = if s.description.is_empty() { say("Sin descripción") } else { &s.description };
        let waiting = if s.waiting {
            format!(" {}", say("(propuesto antes, sin confirmar)"))
        } else {
            String::new()
        };
        format!("{name}, {}{waiting}", s.date)
    });
    let button = |label: &'static str, action: &str| Button {
        label: say(label),
        data: format!("{action}:{}", p.id),
    };
    let (status, color, buttons) = match p.status {
        ProposalStatus::Open => (
            if p.changes_saved {
                "Al confirmar, cambia el que ya guardaste"
            } else {
                "Nada se guarda hasta que lo confirmes"
            },
            0x003A_3CA6,
            vec![button("Confirmar", "c"), button("Editar", "e"), button("Cancelar", "x")],
        ),
        ProposalStatus::Confirmed => {
            let undo = if p.changes_saved { "Dejarlo como estaba" } else { "Deshacer" };
            ("Guardado", 0x001C_7A52, vec![button(undo, "u")])
        }
        ProposalStatus::Cancelled => ("Cancelado", 0x0074_877C, vec![]),
        ProposalStatus::Replaced => ("Corregido más abajo", 0x0074_877C, vec![]),
        ProposalStatus::Expired => ("Venció sin confirmar", 0x0074_877C, vec![]),
        ProposalStatus::Undone => ("Eliminado", 0x0074_877C, vec![]),
    };
    Card {
        title: format!("{kind}: {}", book.region.money(d.amount, currency(&d.account_id))),
        lines,
        similar: similar.collect(),
        status: say(status),
        color,
        buttons,
    }
}
