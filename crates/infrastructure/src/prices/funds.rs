use super::{Date, Fund, Quotes, Row, ask, day, field, is_fund_code, price, text};

const FUNDS: &str = "qhpu-8ixx";
const KEY: [&str; 5] = [
    "tipo_entidad",
    "codigo_entidad",
    "codigo_negocio",
    "principal_compartimento",
    "tipo_participacion",
];

pub(super) fn fund_prices(base: &str, code: &str, since: Date) -> Result<Quotes, String> {
    if !is_fund_code(code) {
        return Err("invalid fund code".into());
    }
    let key: Vec<String> =
        KEY.iter().zip(code.split('-')).map(|(name, v)| format!("{name}='{v}'")).collect();
    let filter = format!("{} AND fecha_corte>='{since}'", key.join(" AND "));
    let query = [
        ("$select", "fecha_corte,valor_unidad_operaciones"),
        ("$where", filter.as_str()),
        ("$order", "fecha_corte DESC"),
        ("$limit", "2000"),
    ];
    let rows: Vec<Row> = ask(format!("{base}/{FUNDS}.json"), &query)?;
    let quote = |r: &Row| Some((day(r, "fecha_corte")?, price(r, "valor_unidad_operaciones")?));
    Ok(rows.iter().filter_map(quote).collect())
}

pub(super) fn fund_list(base: &str) -> Result<Vec<Fund>, String> {
    // The last days are incomplete until every entity reports: the fullest of the recent ones wins.
    let query = [
        ("$select", "fecha_corte,count(*) as n"),
        ("$group", "fecha_corte"),
        ("$order", "fecha_corte DESC"),
        ("$limit", "10"),
    ];
    let days: Vec<Row> = ask(format!("{base}/{FUNDS}.json"), &query)?;
    let count = |r: &Row| field(r, "n").parse::<u32>().unwrap_or(0);
    let fullest = days
        .iter()
        .filter_map(|r| Some((count(r), day(r, "fecha_corte")?)))
        .max()
        .ok_or("no days in the answer")?
        .1;
    let select =
        format!("{},nombre_entidad,nombre_patrimonio,valor_unidad_operaciones", KEY.join(","));
    let filter = format!("fecha_corte='{fullest}'");
    let query = [("$select", select.as_str()), ("$where", filter.as_str()), ("$limit", "5000")];
    let rows: Vec<Row> = ask(format!("{base}/{FUNDS}.json"), &query)?;
    let mut funds: Vec<Fund> = rows
        .iter()
        .filter_map(|r| {
            Some(Fund {
                code: KEY.map(|k| field(r, k)).join("-"),
                name: text(r, "nombre_patrimonio"),
                entity: text(r, "nombre_entidad"),
                participation: field(r, "tipo_participacion").to_owned(),
                price: price(r, "valor_unidad_operaciones")?,
                date: fullest,
            })
        })
        .filter(|f| is_fund_code(&f.code))
        .collect();
    funds.sort_by(|a, b| (&a.name, &a.code).cmp(&(&b.name, &b.code)));
    // The source repeats some rows.
    funds.dedup_by(|a, b| a.code == b.code);
    Ok(funds)
}
