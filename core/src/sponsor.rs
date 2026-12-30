//! Adapted from Aeri sponsorblock.rs. Send only the short digest prefix.
use crate::model::*;
use serde_json::{Value, json};
use sha2::{Digest, Sha256};
pub async fn segments(client: &reqwest::Client, r: &Value) -> anyhow::Result<Value> {
    let id = str_at(r, "id");
    anyhow::ensure!(video_id(id), "Invalid video");
    let hash = Sha256::digest(id);
    let cats = arr(&r["categories"])
        .iter()
        .filter_map(Value::as_str)
        .filter(|s| {
            matches!(
                *s,
                "sponsor" | "selfpromo" | "interaction" | "music_offtopic" | "intro" | "outro"
            )
        })
        .collect::<Vec<_>>();
    if cats.is_empty() {
        return Ok(json!([]));
    }
    let req = client
        .get(format!(
            "https://sponsor.ajay.app/api/skipSegments/{:02x}{:02x}",
            hash[0], hash[1]
        ))
        .query(&[
            ("categories", json!(cats).to_string()),
            ("actionType", "skip".into()),
        ]);
    let v = crate::innertube::fetch(req, 2097152).await?;
    let mut out = vec![];
    for row in arr(&v).iter().filter(|v| v["videoID"] == id) {
        for part in arr(&row["segments"]) {
            if part["actionType"] == "skip" && cats.contains(&str_at(part, "category")) {
                out.push(json!([
                    part["segment"][0],
                    part["segment"][1],
                    part["videoDuration"]
                ]));
            }
        }
    }
    Ok(json!(out))
}
