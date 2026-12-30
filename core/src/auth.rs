//! Only OAuth Data API requests may carry an access token. No automatic redirects.
use crate::{
    innertube::{Api, fetch},
    model::*,
    youtube::parse::picture,
};
use anyhow::{Result, bail, ensure};
use serde_json::{Value, json};

fn renamed_playlist(current: &Value, id: &str, title: &str) -> Result<Value> {
    ensure!(valid_id(id) && current["id"] == id, "Playlist unavailable.");
    let title = title.trim();
    ensure!(
        !title.is_empty() && title.chars().count() <= 150,
        "Invalid playlist name."
    );
    let mut body = json!({"id":id,"snippet":{"title":title}});
    for key in ["description", "defaultLanguage"] {
        if let Some(value) = current["snippet"].get(key) {
            body["snippet"][key] = value.clone();
        }
    }
    if let Some(localizations) = current.get("localizations") {
        body["localizations"] = localizations.clone();
    }
    Ok(body)
}

#[test]
fn rename_preserves_playlist_metadata() {
    let row = json!({"id":"PL1","snippet":{"title":"Old","defaultLanguage":"en","description":"Notes","channelId":"UC1"},"localizations":{"de":{"title":"Titel"}}});
    let updated = renamed_playlist(&row, "PL1", "New").unwrap();
    assert_eq!(
        updated["snippet"],
        json!({"title":"New","description":"Notes","defaultLanguage":"en"})
    );
    assert_eq!(updated["localizations"], row["localizations"]);
    assert!(renamed_playlist(&row, "PL2", "New").is_err());
    assert!(renamed_playlist(&row, "PL1", " ").is_err());
}
impl Api {
    pub async fn google(&self, r: &Value, token: &str) -> Result<Value> {
        ensure!(!token.is_empty(), "Sign in first.");
        let mode = str_at(r, "mode");
        let id = str_at(r, "id");
        let base = "https://www.googleapis.com/youtube/v3/";
        let mut args = vec![("part", "snippet"), ("maxResults", "50")];
        let route = match mode {
            "profile" => {
                args.push(("mine", "true"));
                "channels"
            }
            "subscriptions" => {
                args.push(("mine", "true"));
                args.push(("order", "alphabetical"));
                "subscriptions"
            }
            "liked" => {
                args.push(("myRating", "like"));
                "videos"
            }
            "playlists" => {
                args.push(("mine", "true"));
                "playlists"
            }
            "playlist" => {
                ensure!(valid_id(id), "Invalid playlist");
                args.push(("playlistId", id));
                "playlistItems"
            }
            "popular" => {
                args.push(("chart", "mostPopular"));
                args.push(("regionCode", str_at(r, "country")));
                "videos"
            }
            "like" | "unlike" => {
                ensure!(video_id(id), "Invalid video");
                return fetch(
                    self.http
                        .post(format!("{base}videos/rate"))
                        .query(&[
                            ("id", id),
                            ("rating", if mode == "like" { "like" } else { "none" }),
                        ])
                        .bearer_auth(token),
                    65536,
                )
                .await;
            }
            "renamePlaylist" => {
                ensure!(valid_id(id), "Invalid playlist");
                let url = format!("{base}playlists");
                let current = fetch(
                    self.http
                        .get(&url)
                        .query(&[("part", "snippet,localizations"), ("id", id)])
                        .bearer_auth(token),
                    1048576,
                )
                .await?;
                let body = renamed_playlist(&current["items"][0], id, str_at(r, "content"))?;
                let part = if body.get("localizations").is_some() {
                    "snippet,localizations"
                } else {
                    "snippet"
                };
                return fetch(
                    self.http
                        .put(url)
                        .query(&[("part", part)])
                        .json(&body)
                        .bearer_auth(token),
                    1048576,
                )
                .await;
            }
            "subscribe" | "createPlaylist" | "addVideo" | "postComment" | "reply" => {
                let content = str_at(r, "content");
                let (url, body) = match mode {
                    "subscribe" => (
                        "subscriptions",
                        json!({"resourceId":{"kind":"youtube#channel","channelId":id}}),
                    ),
                    "createPlaylist" => ("playlists", json!({"title":content})),
                    "addVideo" => (
                        "playlistItems",
                        json!({"playlistId":id,"resourceId":{"kind":"youtube#video","videoId":content}}),
                    ),
                    "postComment" => (
                        "commentThreads",
                        json!({"videoId":id,"topLevelComment":{"snippet":{"textOriginal":content}}}),
                    ),
                    _ => ("comments", json!({"parentId":id,"textOriginal":content})),
                };
                let res = fetch(
                    self.http
                        .post(format!("{base}{url}"))
                        .query(&[("part", "snippet")])
                        .json(&json!({"snippet":body}))
                        .bearer_auth(token),
                    262144,
                )
                .await?;
                return Ok(json!({"id":res["id"]}));
            }
            "unsubscribe" | "removeVideo" => {
                let route = if mode == "unsubscribe" {
                    "subscriptions"
                } else {
                    "playlistItems"
                };
                return fetch(
                    self.http
                        .delete(format!("{base}{route}"))
                        .query(&[("id", id)])
                        .bearer_auth(token),
                    65536,
                )
                .await;
            }
            _ => bail!("Unknown account operation."),
        };
        if !str_at(r, "next").is_empty() {
            args.push(("pageToken", str_at(r, "next")))
        }
        let v = fetch(
            self.http
                .get(format!("{base}{route}"))
                .query(&args)
                .bearer_auth(token),
            4194304,
        )
        .await?;
        let mut p = Page {
            source: "YouTube Data API".into(),
            next: text(&v["nextPageToken"]),
            ..Default::default()
        };
        for row in arr(&v["items"]) {
            let s = &row["snippet"];
            let (key, kind) = match mode {
                "subscriptions" => (&s["resourceId"]["channelId"], "channel"),
                "profile" => (&row["id"], "channel"),
                "playlists" => (&row["id"], "accountPlaylist"),
                "playlist" => (&s["resourceId"]["videoId"], "video"),
                _ => (&row["id"], "video"),
            };
            let thumbnail = &s["thumbnails"];
            p.items.push(Item {
                id: text(key),
                kind: kind.into(),
                title: text(&s["title"]),
                author: text(&s["channelTitle"]),
                channel: text(&s["channelId"]),
                reference: text(&row["id"]),
                thumbnail: picture(
                    thumbnail["medium"]["url"]
                        .as_str()
                        .unwrap_or(str_at(&thumbnail["default"], "url")),
                ),
                ..Default::default()
            });
        }
        Ok(serde_json::to_value(p)?)
    }
}
