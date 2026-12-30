pub mod parse;

use crate::{
    innertube::{Api, Surface, fetch},
    model::{Item, Page, arr, str_at, valid_id, video_id},
};
use anyhow::{Result, bail, ensure};
use base64::{Engine, engine::general_purpose::STANDARD};
use futures_util::{StreamExt, stream};
use serde_json::{Value, json};
use std::collections::HashSet;

// Public search filter values returned by YouTube's searchFilterGroupRenderer.
fn filters(r: &Value) -> String {
    let mut flags = Vec::new();
    let mut body = Vec::new();
    if str_at(r, "sort") == "popular" {
        body.extend([8u8, 3]);
    }
    let filter = match str_at(r, "date") {
        "today" => 2,
        "week" => 3,
        "month" => 4,
        "year" => 5,
        _ => 0,
    };
    if filter != 0 {
        flags.extend([8u8, filter]);
    }
    let kind = match str_at(r, "type") {
        "video" | "live" => 1,
        "channel" => 2,
        "playlist" => 3,
        "short" => 9,
        _ => 0,
    };
    if kind != 0 {
        flags.extend([16u8, kind]);
    }
    let length = match str_at(r, "duration") {
        "short" => 4,
        "medium" => 5,
        "long" => 2,
        _ => 0,
    };
    if length != 0 && matches!(kind, 0 | 1) {
        flags.extend([24u8, length]);
    }
    if str_at(r, "type") == "live" {
        flags.extend([64u8, 1]);
    }
    if !flags.is_empty() {
        body.extend([18, flags.len() as u8]);
        body.extend(flags);
    }
    STANDARD
        .encode(body)
        .replace('=', "%3D")
        .replace('/', "%2F")
        .replace('+', "%2B")
}
fn music_filter(kind: &str) -> &'static str {
    // From aeri/src/ytm.rs Filter::params.
    match kind {
        "album" => "EgWKAQIYAWoQEAMQBBAJEAoQBRAREBAQFQ%3D%3D",
        "artist" => "EgWKAQIgAWoQEAMQBBAJEAoQBRAREBAQFQ%3D%3D",
        "playlist" => "EgeKAQQoADgBahIQAxAEEAkQDhAKEAUQERAQEBU%3D",
        "episode" => "EgWKAQJIAWoQEAMQBBAJEAoQBRAREBAQFQ%3D%3D",
        _ => "EgWKAQIIAWoQEAMQBBAJEAoQBRAREBAQFQ%3D%3D",
    }
}

impl Api {
    pub async fn suggest(&self, q: &str) -> Result<Value> {
        ensure!((1..=300).contains(&q.len()), "Type a shorter search.");
        let v = fetch(
            self.http
                .get("https://suggestqueries.google.com/complete/search")
                .query(&[("client", "firefox"), ("ds", "yt"), ("q", q)]),
            65536,
        )
        .await?;
        Ok(json!(
            arr(&v[1])
                .iter()
                .filter_map(Value::as_str)
                .take(8)
                .collect::<Vec<_>>()
        ))
    }

    pub async fn page(&self, r: &Value) -> Result<Page> {
        let mode = str_at(r, "mode");
        let id = str_at(r, "id");
        let q = str_at(r, "q").trim();
        let next = str_at(r, "next");
        ensure!(
            q.len() <= 500 && next.len() < 32768 && id.len() < 160,
            "Request is too long."
        );
        let private = r["private"] == true;
        // A forced network read must replace the normal entry, not leave a stale
        // page behind for the next visit.
        let mut request = r.clone();
        if let Some(map) = request.as_object_mut() {
            map.remove("refresh");
        }
        let key = request.to_string();
        if !private
            && r["refresh"] != true
            && let Some(p) = self.cache.get(&key)
        {
            return Ok(p);
        }
        let (surface, endpoint, mut body) = match mode {
            "home" => (
                Surface::Video,
                "browse",
                json!({"browseId":"FEwhat_to_watch"}),
            ),
            "search" | "shorts" | "explore" => {
                let mut request = r.clone();
                if mode == "shorts" {
                    request["type"] = "short".into();
                }
                if mode == "explore" {
                    request["type"] = "video".into();
                }
                ensure!(!q.is_empty() || !next.is_empty(), "Enter a search.");
                let mut b = json!({"query":q});
                let s = filters(&request);
                if !s.is_empty() {
                    b["params"] = s.into();
                }
                (Surface::Video, "search", b)
            }
            "music" => {
                ensure!(!q.is_empty() || !next.is_empty(), "Enter a search.");
                (
                    Surface::Music,
                    "search",
                    json!({"query":q,"params":music_filter(str_at(r,"type"))}),
                )
            }
            "musicHome" | "musicExplore" | "musicCharts" => (
                Surface::Music,
                "browse",
                json!({"browseId":match mode{
                    "musicHome"=>"FEmusic_home","musicCharts"=>"FEmusic_charts",_=>"FEmusic_explore"
                }}),
            ),
            "channel" => {
                ensure!(id.starts_with("UC") && valid_id(id), "Invalid channel.");
                let section = match str_at(r, "section") {
                    "shorts" => "EgZzaG9ydHPyBgUKA5oBAA%3D%3D",
                    "live" => "EgdzdHJlYW1z8gYECgJ6AA%3D",
                    "playlists" => "EglwbGF5bGlzdHPyBgoKCEIGCgIQaCIA",
                    "podcasts" => "Eghwb2RjYXN0c_IGBQoDugEA",
                    _ => "EgZ2aWRlb3PyBgQKAjoA",
                };
                (
                    Surface::Video,
                    "browse",
                    json!({"browseId":id,"params":section}),
                )
            }
            "playlist" | "musicCollection" => {
                ensure!(valid_id(id), "Invalid collection.");
                let music = mode == "musicCollection";
                (
                    if music {
                        Surface::Music
                    } else {
                        Surface::Video
                    },
                    "browse",
                    json!({"browseId":if music{id.to_owned()}else{format!("VL{id}")}}),
                )
            }
            "next" => {
                ensure!(video_id(id), "Invalid video.");
                (Surface::Video, "next", json!({"videoId":id}))
            }
            "comments" | "replies" => {
                ensure!(!next.is_empty(), "Comments are unavailable.");
                (Surface::Video, "next", json!({}))
            }
            _ => bail!("Unknown page."),
        };
        if !next.is_empty() {
            body = json!({"continuation":next});
        }
        let data = self.call(surface, endpoint, body, r).await?;
        let mut p = parse::parse(&data, mode);
        if mode == "shorts" {
            p.items.retain(|i| i.kind == "short");
            p.source = "YouTube · Public Shorts search".into();
        }
        if mode == "explore" {
            p.source = format!("YouTube search · {q}");
        }
        if mode == "channel" && p.channel.is_empty() {
            p.channel = id.to_owned();
            for i in &mut p.items {
                if i.channel.is_empty() {
                    i.channel = id.into()
                }
            }
        }
        if mode == "home" && p.items.is_empty() {
            p.description =
                "YouTube did not return a guest Home feed. Choose Explore or a local source."
                    .into();
        }
        if p.next == next {
            p.next.clear()
        }
        if !private && !p.items.is_empty() && key.len() < 8192 {
            self.cache.put(key, p.clone());
        }
        Ok(p)
    }

    /// One bounded batch of public uploads. Names and IDs come from the selected
    /// subscription source. No credentials are sent to a channel endpoint.
    pub async fn uploads(&self, channels: &[Item], r: &Value) -> Result<Page> {
        let pages = stream::iter(
            channels
                .iter()
                .filter(|c| c.id.starts_with("UC") && valid_id(&c.id))
                .take(8)
                .map(|c| async move {
                    let mut input = json!({"mode":"channel","id":c.id});
                    for k in ["language", "country", "private", "restricted", "refresh"] {
                        input[k] = r[k].clone();
                    }
                    self.page(&input)
                        .await
                        .unwrap_or_default()
                        .items
                        .into_iter()
                        .filter(Item::playable)
                        .take(30)
                }),
        )
        .buffer_unordered(3)
        .collect::<Vec<_>>()
        .await;
        let mut ids = HashSet::new();
        let mut items: Vec<_> = pages
            .into_iter()
            .flatten()
            .filter(|x| ids.insert(x.id.clone()))
            .collect();
        items.sort_by_key(|i| std::cmp::Reverse(i.published));
        ensure!(
            channels.is_empty() || !items.is_empty(),
            "Could not load recent uploads."
        );
        Ok(Page {
            items,
            source: "Recent public uploads".into(),
            ..Default::default()
        })
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn filter_params() {
        assert_eq!(filters(&json!({"type":"short"})), "EgIQCQ%3D%3D");
        assert_eq!(filters(&json!({"duration":"long"})), "EgIYAg%3D%3D");
        assert_eq!(filters(&json!({"sort":"popular"})), "CAM%3D");
    }
}
