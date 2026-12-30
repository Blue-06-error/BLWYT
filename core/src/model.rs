//! Domain types for Compose. Adapted from Aeri's Track/Card/Shelf split.
use serde::{Deserialize, Serialize};
use serde_json::Value;

#[derive(Debug, Clone, Default, Deserialize, Serialize, PartialEq)]
#[serde(default, rename_all = "camelCase")]
pub struct Item {
    pub id: String,
    pub title: String,
    pub author: String,
    pub channel: String,
    pub thumbnail: String,
    pub meta: String,
    pub duration: String,
    pub kind: String,
    pub position: i64,
    pub length: i64,
    pub reference: String,
    pub continuation: String,
    pub published: i64,
}

impl Item {
    pub fn video(id: &str, title: &str) -> Self {
        Self {
            id: id.to_owned(),
            title: title.to_owned(),
            kind: "video".into(),
            thumbnail: format!("https://i.ytimg.com/vi/{id}/mqdefault.jpg"),
            ..Default::default()
        }
    }
    pub fn playable(&self) -> bool {
        matches!(
            self.kind.as_str(),
            "video" | "short" | "track" | "live" | "local"
        )
    }
}

#[derive(Clone, Debug, Default, Deserialize, Serialize)]
#[serde(default, rename_all = "camelCase")]
pub struct Page {
    pub items: Vec<Item>,
    pub next: String,
    pub title: String,
    pub subtitle: String,
    pub avatar: String,
    pub banner: String,
    pub description: String,
    pub source: String,
    pub chips: Vec<String>,
    pub comments: String,
    pub sorts: Vec<(String, String)>,
    pub chapters: Vec<(u64, String)>,
    pub channel: String,
}

pub fn valid_id(id: &str) -> bool {
    !id.is_empty()
        && id.len() <= 150
        && id
            .bytes()
            .all(|b| b.is_ascii_alphanumeric() || b"_-".contains(&b))
}
pub fn video_id(id: &str) -> bool {
    id.len() == 11 && valid_id(id)
}

pub fn video_link(s: &str) -> Option<String> {
    let u = url::Url::parse(s).ok()?;
    if !matches!(u.scheme(), "http" | "https") {
        return None;
    }
    let h = u.host_str()?;
    let p = u.path().trim_matches('/');
    let id = if h == "youtu.be" {
        p.to_owned()
    } else if h == "youtube.com" || h.ends_with(".youtube.com") {
        if p == "watch" {
            u.query_pairs().find(|(k, _)| k == "v")?.1.into_owned()
        } else {
            let (kind, id) = p.split_once('/')?;
            if !matches!(kind, "shorts" | "live" | "embed") {
                return None;
            }
            id.to_owned()
        }
    } else {
        return None;
    };
    video_id(&id).then_some(id)
}

pub fn str_at<'a>(v: &'a Value, k: &str) -> &'a str {
    v.get(k).and_then(Value::as_str).unwrap_or_default()
}
pub fn arr(v: &Value) -> &[Value] {
    v.as_array().map(Vec::as_slice).unwrap_or_default()
}
pub fn text(v: &Value) -> String {
    if let Some(s) = v
        .as_str()
        .or_else(|| v["simpleText"].as_str())
        .or_else(|| v["content"].as_str())
    {
        return s.into();
    }
    arr(&v["runs"])
        .iter()
        .filter_map(|r| r["text"].as_str())
        .collect()
}
pub fn now() -> i64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .unwrap_or_default()
        .as_secs() as i64
}
pub fn published(s: &str) -> i64 {
    if let Ok(t) = time::OffsetDateTime::parse(s, &time::format_description::well_known::Rfc3339) {
        return t.unix_timestamp();
    }
    let mut parts = s.split_whitespace();
    let n = parts.next().unwrap_or_default();
    let digits = n.chars().take_while(|c| c.is_ascii_digit()).count();
    let Ok(amount) = n[..digits].parse::<i64>() else {
        return 0;
    };
    let unit = if digits < n.len() {
        &n[digits..]
    } else {
        parts.next().unwrap_or("")
    };
    let factor = match unit.trim_end_matches('s') {
        "second" | "" => 1,
        "m" | "minute" => 60,
        "h" | "hour" => 3600,
        "day" | "d" => 86400,
        "week" | "w" => 604800,
        "month" | "mo" => 2592000,
        "year" | "y" => 31536000,
        _ => return 0,
    };
    now().saturating_sub(amount.saturating_mul(factor))
}
