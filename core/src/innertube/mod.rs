//! Guest metadata only. Context and visitor lifecycle adapted from Aeri ytmapi.rs.
//! OAuth is handled by a separate origin-bound client in auth.rs.
use crate::cache::Cache;
use crate::model::str_at;
use anyhow::{Context, Result, bail, ensure};
use reqwest::{Client, RequestBuilder};
use serde_json::{Value, json};
use std::sync::Mutex;
use std::time::{Duration, Instant};

#[derive(Clone, Copy, PartialEq, Eq)]
pub enum Surface {
    Video,
    Music,
}
impl Surface {
    pub fn config(self) -> (&'static str, &'static str, &'static str, &'static str) {
        match self {
            Self::Video => ("https://www.youtube.com", "WEB", "1", "2.20251120.01.00"),
            Self::Music => (
                "https://music.youtube.com",
                "WEB_REMIX",
                "67",
                "1.20261006.10.00",
            ),
        }
    }
}
pub struct Api {
    pub http: Client,
    pub cache: Cache,
    visitors: [Mutex<Option<(String, Instant)>>; 2],
}
impl Api {
    pub fn new() -> Result<Self> {
        let http = Client::builder()
            .connect_timeout(Duration::from_secs(12))
            .timeout(Duration::from_secs(28))
            .redirect(reqwest::redirect::Policy::none())
            .user_agent("BLWYT/0.5 (Android; public metadata)")
            .pool_max_idle_per_host(3)
            .https_only(true)
            .build()?;
        Ok(Self {
            http,
            cache: Cache::default(),
            visitors: Default::default(),
        })
    }
    pub fn clear(&self) {
        self.cache.clear();
        for v in &self.visitors {
            if let Ok(mut g) = v.lock() {
                *g = None;
            }
        }
    }

    pub async fn call(
        &self,
        surface: Surface,
        endpoint: &str,
        mut body: Value,
        req: &Value,
    ) -> Result<Value> {
        ensure!(
            matches!(endpoint, "browse" | "search" | "next"),
            "Unknown guest operation"
        );
        let (origin, client, code, version) = surface.config();
        let private = req["private"] == true;
        let state = &self.visitors[surface as usize];
        let visitor = if private {
            None
        } else {
            state.lock().ok().and_then(|v| {
                v.as_ref()
                    .filter(|(_, t)| t.elapsed() < Duration::from_secs(86400))
                    .map(|(s, _)| s.clone())
            })
        };
        let language = str_at(req, "language");
        let country = str_at(req, "country");
        let valid = |s: &str| s.len() == 2 && s.bytes().all(|b| b.is_ascii_alphabetic());
        body["context"] = json!({"client":{"clientName":client,"clientVersion":version,
            "hl":if valid(language){language}else{"en"},"gl":if valid(country){country}else{"US"}}});
        if req["restricted"] == true {
            body["context"]["user"]["enableSafetyMode"] = true.into();
        }
        let mut send = self
            .http
            .post(format!("{origin}/youtubei/v1/{endpoint}?prettyPrint=false"))
            .header("Origin", origin)
            .header("X-YouTube-Client-Name", code)
            .header("X-YouTube-Client-Version", version);
        if let Some(v) = visitor {
            send = send.header("X-Goog-Visitor-Id", &v);
            body["context"]["client"]["visitorData"] = v.into();
        }
        let response = fetch(send.json(&body), 8_388_608).await?;
        if !private
            && let Some(v) = response["responseContext"]["visitorData"]
                .as_str()
                .filter(|s| s.len() < 4096)
            && let Ok(mut session) = state.lock()
        {
            *session = Some((v.to_owned(), Instant::now()));
        }
        Ok(response)
    }
}

pub async fn fetch(send: RequestBuilder, limit: usize) -> Result<Value> {
    let mut response = send.send().await.map_err(|e| {
        if e.is_timeout() {
            anyhow::anyhow!("Request timed out. Try again.")
        } else {
            anyhow::anyhow!("Cannot reach the service. Check your connection.")
        }
    })?;
    let status = response.status().as_u16();
    if !(200..300).contains(&status) {
        match status {
            401 => bail!("Authorization expired. Reconnect your account."),
            403 => bail!("Access denied or API quota exceeded (403)."),
            404 => bail!("Content not found (404)."),
            429 => bail!("Too many requests. Please try again later."),
            _ => bail!("Service returned HTTP {status}."),
        }
    }
    if status == 204 {
        return Ok(json!({}));
    }
    let mut buf = Vec::new();
    while let Some(chunk) = response
        .chunk()
        .await
        .map_err(|_| anyhow::anyhow!("Incomplete response."))?
    {
        ensure!(
            buf.len() + chunk.len() <= limit,
            "Response exceeds size limit."
        );
        buf.extend_from_slice(&chunk);
    }
    if buf.is_empty() {
        return Ok(json!({}));
    }
    serde_json::from_slice(&buf).context("Unrecognized service reply.")
}
