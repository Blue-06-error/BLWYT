use crate::model::*;
use anyhow::{Result, ensure};
use serde_json::Value;

pub enum Entry {
    Term(String),
    Watch(Item, i64),
    List(String, Item),
    Like(Item),
}
pub fn parse(format: &str, body: &str, name: &str) -> Result<Vec<Entry>> {
    let mut out = vec![];
    ensure!(
        body.len() <= 20_000_000,
        "Split large exports into smaller files."
    );
    let body = body.trim_start_matches('\u{feff}').trim();
    if body.starts_with('[') {
        let rows: Value = serde_json::from_str(body)?;
        for row in arr(&rows) {
            let title = str_at(row, "title");
            if format == "search" {
                let q = title.strip_prefix("Searched for ").unwrap_or(title);
                if !q.is_empty() {
                    out.push(Entry::Term(q.into()))
                }
            } else if let Some(id) = video_link(str_at(row, "titleUrl")) {
                let mut i = Item::video(&id, title.strip_prefix("Watched ").unwrap_or(title));
                i.author = text(&row["subtitles"][0]["name"]);
                if let Some(cid) = str_at(&row["subtitles"][0], "url")
                    .split("/channel/")
                    .nth(1)
                {
                    i.channel = cid.into();
                }
                out.push(Entry::Watch(i, published(str_at(row, "time"))));
            }
        }
    } else {
        let mut reader = csv::ReaderBuilder::new()
            .flexible(true)
            .from_reader(body.as_bytes());
        for row in reader.records() {
            let row = row?;
            let id = row.get(0).unwrap_or("").trim();
            if format == "subscriptions" && id.starts_with("UC") && valid_id(id) {
                out.push(Entry::List(
                    "Subscriptions".into(),
                    Item {
                        id: id.into(),
                        kind: "channel".into(),
                        title: row.get(2).unwrap_or(id).into(),
                        ..Default::default()
                    },
                ));
            } else if video_id(id) {
                let i = Item::video(id, id);
                out.push(if format == "likes" {
                    Entry::Like(i)
                } else {
                    Entry::List(
                        format!("Imported · {}", name.chars().take(35).collect::<String>()),
                        i,
                    )
                });
            }
        }
    }
    ensure!(
        !out.is_empty(),
        "No usable entries. Select the matching Takeout JSON or CSV file."
    );
    Ok(out)
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn formats() {
        assert_eq!(
            parse(
                "watch",
                r#"[{"titleUrl":"https://youtu.be/abcdefghijk","title":"Watched Test"}]"#,
                ""
            )
            .unwrap()
            .len(),
            1
        );
        assert_eq!(
            parse(
                "subscriptions",
                "Channel ID,URL,Name\nUCabc,example,Test",
                ""
            )
            .unwrap()
            .len(),
            1
        );
    }
}
