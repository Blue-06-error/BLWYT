pub fn valid_id(id: &str) -> bool {
    let b = id.as_bytes();
    let plain = |c: u8| c.is_ascii_lowercase() || c.is_ascii_digit();
    let device = matches!(id, "con" | "prn" | "aux" | "nul")
        || (b.len() == 4
            && (id.starts_with("com") || id.starts_with("lpt"))
            && b[3].is_ascii_digit());
    (3..=40).contains(&b.len())
        && plain(b[0])
        && plain(b[b.len() - 1])
        && b.iter().all(|&c| plain(c) || c == b'-')
        && !device
}

/// What every value of a shared theme keeps to: numbers within a million either way, lists
/// of 64 at most, text no longer than an icon's path may be. So no number comes out of the
/// file infinite, and nothing is drawn thousands of times over.
fn within_limits(v: &serde_json::Value) -> Result<(), &'static str> {
    use serde_json::Value;
    match v {
        Value::Number(n) if !n.as_f64().is_some_and(|f| f.abs() <= 1e6) => {
            Err("a number is far too large")
        }
        Value::String(s) if s.len() > 20_000 => Err("a text is far too long"),
        Value::Array(a) if a.len() > 64 => Err("a list has more than 64 entries"),
        Value::Array(a) => a.iter().try_for_each(within_limits),
        Value::Object(o) => o.values().try_for_each(within_limits),
        _ => Ok(()),
    }
}
pub fn validate(v: serde_json::Value) -> anyhow::Result<serde_json::Value> {
    anyhow::ensure!(v.to_string().len() <= 524288, "Theme exceeds 512 KB.");
    within_limits(&v).map_err(|s| anyhow::anyhow!(s))?;
    anyhow::ensure!(
        valid_id(crate::model::str_at(&v, "id")) && !crate::model::str_at(&v, "name").is_empty(),
        "Invalid theme name or ID."
    );
    Ok(v)
}
