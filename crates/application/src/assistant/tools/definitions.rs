use super::super::model::Tool;
use serde_json::{Value, json};

pub fn all() -> Vec<Tool> {
    let text = |d: &str| json!({ "type": "string", "description": d });
    let date = |d: &str| json!({ "type": "string", "description": format!("{d}, YYYY-MM-DD") });
    let object = |properties: Value, required: Value| {
        json!({ "type": "object", "properties": properties, "required": required,
            "additionalProperties": false })
    };
    let range = json!({ "from": date("First day"), "to": date("Last day") });
    vec![
        Tool {
            name: "propose_transaction",
            description: "Shows the user a transaction to confirm. It saves nothing: only the user can \
                          confirm it. Call it once per purchase, income or transfer.",
            parameters: object(
                json!({
                    "kind": { "type": "string", "enum": ["expense", "income", "transfer"] },
                    "amount": text("Always positive, with a point for decimals and no thousands separator: 25000 or 12.50"),
                    "account": text("Exact name of the account or card the money leaves, or enters if it is an income"),
                    "to_account": text("Only for a transfer: exact name of the account or card it goes to"),
                    "to_amount": text("Only for a transfer between currencies: how much arrives"),
                    "category": text("Exact category from the list. Leave it out if none fits or it is a transfer"),
                    "date": date("When it happened. Today if the user does not say"),
                    "description": text("The shop or what was bought, in a few words"),
                    "note": text("Other details worth keeping"),
                    "refund": { "type": "boolean", "description": "Money given back from an earlier expense" },
                    "installments": { "type": "integer", "description": "Only for a card purchase. 1 if not said" },
                    "with_interest": { "type": "boolean", "description": "Only with 2 or more installments. True if not said" },
                    "corrects": { "type": "integer", "description": "Number of the proposal this one corrects, open or already saved" },
                    "photos": { "type": "array", "items": { "type": "integer" },
                        "description": "Numbers of the photos kept with this transaction. Leave it out to keep those of this message; say them only if there are several and not all belong to it, or if it is one of an earlier message" }
                }),
                json!(["kind", "amount", "account"]),
            ),
        },
        Tool {
            name: "get_balances",
            description: "Balance of every account, investment and loan, and what is owed on each card.",
            parameters: object(json!({}), json!([])),
        },
        Tool {
            name: "get_summary",
            description: "Income, expenses and expenses by category between two dates, with the totals.",
            parameters: object(range.clone(), json!(["from", "to"])),
        },
        Tool {
            name: "search_transactions",
            description: "Finds transactions. Gives how many there are, their total and the 20 most recent.",
            parameters: object(
                json!({
                    "text": text("Words of the description or the note"),
                    "account": text("Exact name"),
                    "category": text("Exact category from the list"),
                    "kind": { "type": "string", "enum": ["expense", "income", "transfer"] },
                    "from": date("First day"), "to": date("Last day")
                }),
                json!([]),
            ),
        },
        Tool {
            name: "get_upcoming",
            description: "What has to be paid and received between two dates: cards, subscriptions, loans and CDTs.",
            parameters: object(range, json!(["from", "to"])),
        },
        Tool {
            name: "get_budgets",
            description: "Limit and expenses of this month in each category with a budget.",
            parameters: object(json!({}), json!([])),
        },
        Tool {
            name: "get_installments",
            description: "Everything being paid in installments (cuotas): each purchase on a credit card and each \
                          loan, with the value of the installment, how many are left, what is still owed and \
                          when it ends. Use it for any question about cuotas, purchases still being paid or loans.",
            parameters: object(json!({}), json!([])),
        },
        Tool {
            name: "get_goals",
            description: "Savings goals and the emergency fund: what is saved, what is missing, their milestones \
                          and, for the fund, how many months of expenses it lasts.",
            parameters: object(json!({}), json!([])),
        },
    ]
}
