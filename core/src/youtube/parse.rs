//! Regular YouTube and YouTube Music have distinct card and continuation shapes.
//! Adapted from Aeri src/ytm.rs, with support for current web video renderers.
use crate::model::{Item, Page, arr, published, str_at, text, valid_id, video_id};
use serde_json::Value;
use std::collections::{HashMap, HashSet};

fn visit<'a>(v: &'a Value, key: &str, f: &mut impl FnMut(&'a Value)) {
    match v {
        Value::Object(m) => {
            for (k, x) in m {
                if k == key { f(x) } else { visit(x, key, f) }
            }
        }
        Value::Array(a) => {
            for x in a {
                visit(x, key, f)
            }
        }
        _ => {}
    }
}
pub fn first<'a>(v: &'a Value, key: &str) -> &'a Value {
    if let Some(val) = v.get(key) {
        return val;
    }
    match v {
        Value::Object(m) => m.values().map(|x| first(x, key)).find(|x| !x.is_null()),
        Value::Array(a) => a.iter().map(|x| first(x, key)).find(|x| !x.is_null()),
        _ => None,
    }
    .unwrap_or(&Value::Null)
}

pub fn picture(url: &str) -> String {
    let url = if url.starts_with("//") {
        format!("https:{url}")
    } else {
        url.to_owned()
    };
    if let Ok(parsed) = url::Url::parse(&url)
        && parsed.scheme() == "https"
        && parsed.host_str().is_some_and(|h| {
            [
                "ytimg.com",
                "googleusercontent.com",
                "ggpht.com",
                "youtube.com",
            ]
            .iter()
            .any(|suffix| h == *suffix || h.ends_with(&format!(".{suffix}")))
        })
    {
        return url;
    }
    String::new()
}
fn thumb(v: &Value) -> String {
    for k in ["thumbnails", "sources"] {
        if let Some(t) = arr(first(v, k))
            .iter()
            .filter(|t| t["url"].is_string())
            .min_by_key(|t| t["width"].as_i64().unwrap_or(320).abs_diff(480))
        {
            return picture(str_at(t, "url"));
        }
    }
    String::new()
}
fn token(v: &Value) -> String {
    str_at(first(v, "continuationCommand"), "token").to_owned()
}
fn channel_id(v: &Value) -> String {
    str_at(first(v, "browseEndpoint"), "browseId").to_owned()
}
fn join(fields: &[String]) -> String {
    fields
        .iter()
        .filter(|s| !s.is_empty())
        .cloned()
        .collect::<Vec<_>>()
        .join(" · ")
}
fn normal(r: &Value) -> Item {
    let author = if r["ownerText"].is_object() {
        &r["ownerText"]
    } else {
        &r["shortBylineText"]
    };
    let mut i = Item::video(str_at(r, "videoId"), &text(&r["title"]));
    i.author = text(author);
    i.channel = channel_id(author);
    let date = text(&r["publishedTimeText"]);
    i.published = published(&date);
    i.meta = join(&[text(&r["shortViewCountText"]), date]);
    i.duration = text(&r["lengthText"]);
    if str_at(first(r, "thumbnailOverlayTimeStatusRenderer"), "style") == "LIVE" {
        i.kind = "live".into();
    }
    i
}
fn lockup(r: &Value) -> Item {
    let id = str_at(r, "contentId");
    let md = &r["metadata"]["lockupMetadataViewModel"];
    let title = text(&md["title"]);
    let mut i = Item::video(id, &title);
    let is_playlist = matches!(
        str_at(r, "contentType"),
        "LOCKUP_CONTENT_TYPE_PLAYLIST"
            | "LOCKUP_CONTENT_TYPE_PODCAST"
            | "LOCKUP_CONTENT_TYPE_ALBUM"
    );
    if is_playlist {
        i.kind = "playlist".into();
        i.thumbnail = thumb(&r["contentImage"]);
    }
    let rows = arr(&first(md, "contentMetadataViewModel")["metadataRows"]);
    let mut lines = Vec::new();
    for row in rows {
        let parts: Vec<_> = arr(&row["metadataParts"])
            .iter()
            .map(|p| text(&p["text"]))
            .collect();
        if let Some(last) = parts.last() {
            i.published = i.published.max(published(last));
        }
        lines.push(join(&parts));
    }
    if lines.len() > 1 {
        i.author = lines.remove(0);
    }
    i.meta = join(&lines);
    i.channel = channel_id(md);
    if !i.channel.starts_with("UC") {
        i.channel.clear()
    }
    let badge = first(&r["contentImage"], "thumbnailBadgeViewModel");
    i.duration = text(&badge["text"]);
    if str_at(badge, "badgeStyle").contains("LIVE") {
        i.kind = "live".into();
    }
    i
}

fn short(r: &Value) -> Item {
    let overlay = &r["overlayMetadata"];
    let mut i = Item::video(
        str_at(first(&r["onTap"], "reelWatchEndpoint"), "videoId"),
        &text(&overlay["primaryText"]),
    );
    i.kind = "short".into();
    i.meta = text(&overlay["secondRow"]["metadataParts"][0]["text"]);
    if i.meta.is_empty() {
        i.meta = text(&overlay["secondaryText"]);
    }
    let img = thumb(&r["thumbnailViewModel"]);
    if !img.is_empty() {
        i.thumbnail = img;
    }
    i
}
fn music(r: &Value) -> Item {
    let col = |n: usize| &r["flexColumns"][n]["musicResponsiveListItemFlexColumnRenderer"]["text"];
    let (title, sub) = if col(0).is_object() {
        (text(col(0)), col(1))
    } else {
        (text(&r["title"]), &r["subtitle"])
    };
    let ep = &r["navigationEndpoint"];
    let id = r["playlistItemData"]["videoId"]
        .as_str()
        .or_else(|| ep["watchEndpoint"]["videoId"].as_str())
        .unwrap_or_default();
    let mut i = Item::video(id, &title);
    i.kind = "track".into();
    if id.is_empty() {
        i.id = channel_id(ep);
        i.kind = "musicCollection".into();
        i.thumbnail = thumb(r);
    }
    i.channel = channel_id(sub);
    i.author = text(&sub["runs"][0]["text"]);
    i.meta = arr(&sub["runs"])
        .iter()
        .skip(2)
        .filter_map(|s| s["text"].as_str())
        .collect();
    i.duration = text(&r["fixedColumns"][0]["musicResponsiveListItemFixedColumnRenderer"]["text"]);
    let img = thumb(&r["thumbnail"]);
    if !img.is_empty() {
        i.thumbnail = img;
    }
    i
}
fn card(k: &str, v: &Value) -> Option<Item> {
    match k {
        "videoRenderer"
        | "gridVideoRenderer"
        | "playlistVideoRenderer"
        | "compactVideoRenderer" => Some(normal(v)),
        "channelRenderer" => Some(Item {
            id: text(&v["channelId"]),
            kind: "channel".into(),
            title: text(&v["title"]),
            thumbnail: thumb(&v["thumbnail"]),
            meta: join(&[text(&v["subscriberCountText"]), text(&v["videoCountText"])]),
            ..Default::default()
        }),
        "playlistRenderer" | "gridPlaylistRenderer" => Some(Item {
            id: text(&v["playlistId"]),
            kind: "playlist".into(),
            title: text(&v["title"]),
            thumbnail: thumb(v),
            author: text(&v["shortBylineText"]),
            ..Default::default()
        }),
        "lockupViewModel" => Some(lockup(v)),
        "shortsLockupViewModel" => Some(short(v)),
        "musicResponsiveListItemRenderer" | "musicTwoRowItemRenderer" => Some(music(v)),
        _ => None,
    }
}
fn collect(v: &Value, page: &mut Page, ids: &mut HashSet<String>) {
    if page.items.len() >= 200 {
        return;
    }
    match v {
        Value::Array(a) => {
            for x in a {
                collect(x, page, ids)
            }
        }
        Value::Object(m) => {
            for (k, x) in m {
                if let Some(mut i) = card(k, x) {
                    if i.playable() && !video_id(&i.id) {
                        continue;
                    }
                    if i.title.is_empty() || !valid_id(&i.id) || !ids.insert(i.id.clone()) {
                        continue;
                    }
                    if page.channel.starts_with("UC") && i.channel.is_empty() {
                        i.channel = page.channel.clone();
                        if i.author.is_empty() {
                            i.author = page.title.clone();
                        }
                    }
                    page.items.push(i);
                    continue;
                }
                match k.as_str() {
                    "continuationItemRenderer" => page.next = token(x),
                    "nextContinuationData" => page.next = text(&x["continuation"]),
                    "continuationCommand" if x["innertubeCommand"].is_object() => {
                        page.next = token(x)
                    }
                    "chipViewModel" => {
                        let label = text(&x["text"]);
                        let t = token(&x["tapCommand"]);
                        if !label.is_empty() && !t.is_empty() {
                            page.sorts.push((label, t));
                        }
                    }
                    "chipCloudChipRenderer" => {
                        let s = text(&x["text"]);
                        if !s.is_empty() && !page.chips.contains(&s) {
                            page.chips.push(s);
                        }
                    }
                    "adSlotRenderer"
                    | "promotedVideoRenderer"
                    | "reelPlayerOverlayRenderer"
                    | "menu"
                    | "adPlacements"
                    | "onTap"
                    | "loggingDirectives"
                    | "trackingParams"
                    | "navigationEndpoint"
                    | "feedbackEndpoint"
                    | "responseContext"
                    | "playerOverlays" => {}
                    _ => collect(x, page, ids),
                }
            }
        }
        _ => {}
    }
}

pub fn parse(v: &Value, mode: &str) -> Page {
    if mode == "comments" || mode == "replies" {
        return comments(v);
    }
    let mut p = Page {
        source: "YouTube · Public".into(),
        ..Default::default()
    };
    let mut root = v;
    if mode == "next" && v["contents"].is_object() {
        let watch = &v["contents"]["twoColumnWatchNextResults"];
        let primary = first(&watch["results"], "videoPrimaryInfoRenderer");
        let secondary = first(&watch["results"], "videoSecondaryInfoRenderer");
        let owner = first(&secondary["owner"], "videoOwnerRenderer");
        p.title = text(&primary["title"]);
        p.subtitle = text(&owner["title"]);
        p.channel = channel_id(&owner["navigationEndpoint"]);
        p.avatar = thumb(&owner["thumbnail"]);
        p.description = text(&secondary["attributedDescription"]);
        visit(&watch["results"], "itemSectionRenderer", &mut |s| {
            if str_at(s, "sectionIdentifier") == "comment-item-section" {
                p.comments = token(s);
            }
        });
        visit(&v["playerOverlays"], "chapterRenderer", &mut |ch| {
            if let Some(ms) = ch["timeRangeStartMillis"].as_u64() {
                p.chapters.push((ms, text(&ch["title"])));
            }
        });
        if p.chapters.is_empty() {
            p.chapters = chapters(&p.description);
        }
        root = &watch["secondaryResults"];
        p.source = "YouTube · Related videos".into();
    } else if mode == "channel" {
        let md = first(&v["metadata"], "channelMetadataRenderer");
        p.title = text(&md["title"]);
        p.description = text(&md["description"]);
        p.channel = text(&md["externalId"]);
        p.avatar = thumb(&md["avatar"]);
        p.banner = thumb(first(&v["header"], "banner"));
        if p.banner.is_empty() {
            p.banner = thumb(first(&v["header"], "imageBannerViewModel"));
        }
    } else if mode == "playlist" {
        p.title = text(&first(&v["metadata"], "playlistMetadataRenderer")["title"]);
    }
    if matches!(
        mode,
        "music" | "musicHome" | "musicCharts" | "musicExplore" | "musicCollection"
    ) {
        p.source = "YouTube Music · Public".into();
    }
    collect(root, &mut p, &mut HashSet::new());
    p
}

fn chapters(description: &str) -> Vec<(u64, String)> {
    let mut out = Vec::new();
    for line in description.lines().take(500) {
        let Some((stamp, label)) = line.trim().split_once(' ') else {
            continue;
        };
        if !matches!(stamp.matches(':').count(), 1 | 2) {
            continue;
        }
        let Some(s) = stamp.split(':').try_fold(0u64, |total, p| {
            if p.is_empty() || p.len() > 3 {
                return None;
            }
            let n = p.parse::<u64>().ok()?;
            (n < 60 || total == 0).then_some(total * 60 + n)
        }) else {
            continue;
        };
        if s < 86400 && out.last().is_none_or(|(t, _)| *t < s * 1000) {
            out.push((
                s * 1000,
                label.trim_start_matches(['-', ' ', '–']).to_string(),
            ));
        }
    }
    out
}

fn comments(v: &Value) -> Page {
    let mut p = Page {
        source: "YouTube · Comments".into(),
        ..Default::default()
    };
    let mut threads = HashMap::new();
    visit(v, "commentThreadRenderer", &mut |r| {
        let id = text(first(&r["commentViewModel"], "commentId"));
        threads.insert(id, token(&r["replies"]));
    });
    visit(v, "commentEntityPayload", &mut |r| {
        let info = &r["properties"];
        let a = &r["author"];
        let id = text(&info["commentId"]);
        if id.is_empty() {
            return;
        }
        p.items.push(Item {
            continuation: threads.remove(&id).unwrap_or_default(),
            id,
            title: text(&info["content"]),
            author: text(&a["displayName"]),
            channel: text(&a["channelId"]),
            thumbnail: picture(str_at(a, "avatarThumbnailUrl")),
            kind: "comment".into(),
            meta: text(&info["publishedTime"]),
            reference: text(&r["toolbar"]["replyCount"]),
            ..Default::default()
        });
    });
    visit(v, "continuationItems", &mut |items| {
        for x in arr(items) {
            if x["continuationItemRenderer"].is_object() {
                p.next = token(x);
            }
        }
    });
    for opt in arr(&first(v, "sortFilterSubMenuRenderer")["subMenuItems"]) {
        let t = token(&opt["serviceEndpoint"]);
        if !t.is_empty() {
            p.sorts.push((text(&opt["title"]), t));
        }
    }
    p
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;
    #[test]
    fn old_and_new_video_dedup() {
        let v = json!([{"videoRenderer":{"videoId":"abcdefghijk","title":{"runs":[{"text":"A"},{"text":"B"}]}}},
          {"lockupViewModel":{"contentId":"abcdefghijk","metadata":{"lockupMetadataViewModel":{"title":{"content":"AB"}}}}},
          {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"second"}}}}]);
        let p = parse(&v, "search");
        assert_eq!(p.items.len(), 1);
        assert_eq!(p.items[0].title, "AB");
        assert_eq!(p.next, "second");
    }
    #[test]
    fn chapter_order() {
        assert_eq!(
            chapters("0:00 Begin\n03:10 Next\n1:25 Too early\n23:90 Bad").len(),
            2
        );
    }
}
