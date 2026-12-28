use super::{Quotes, Row, ask, day, price};

const TRM: &str = "32sa-8pi3";
pub(super) fn trm(base: &str) -> Result<Quotes, String> {
    let query =
        [("$select", "valor,vigenciadesde"), ("$order", "vigenciadesde DESC"), ("$limit", "1000")];
    let rows: Vec<Row> = ask(format!("{base}/{TRM}.json"), &query)?;
    let quotes: Quotes =
        rows.iter().filter_map(|r| Some((day(r, "vigenciadesde")?, price(r, "valor")?))).collect();
    if quotes.is_empty() { Err("no rates in the answer".into()) } else { Ok(quotes) }
}
