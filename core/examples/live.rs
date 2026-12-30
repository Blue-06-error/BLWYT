//! Live read-only test. Do not log response bodies, tokens or media URLs.
use aeri_core::innertube::Api;
use serde_json::json;

#[tokio::main(flavor = "current_thread")]
async fn main() -> anyhow::Result<()> {
    let api = Api::new()?;
    let mut failures = Vec::new();
    for mut r in [
        json!({"mode":"search","q":"NASA space station tour","type":"video"}),
        json!({"mode":"shorts","q":"nature"}),
        json!({"mode":"search","q":"NASA","type":"channel"}),
        json!({"mode":"search","q":"NASA","type":"playlist"}),
        json!({"mode":"channel","id":"UCLA_DiR1FfKNvjuUpBHmylQ"}),
        json!({"mode":"playlist","id":"UULA_DiR1FfKNvjuUpBHmylQ"}),
        json!({"mode":"music","q":"classical"}),
        json!({"mode":"musicHome"}),
        json!({"mode":"musicCharts"}),
        json!({"mode":"next","id":"aqz-KE-bpKQ"}),
    ] {
        let mode = format!("{} {}", r["mode"], r["type"]);
        let check = async {
            let p = api.page(&r).await?;
            println!("{mode}: {} items", p.items.len());
            anyhow::ensure!(!p.items.is_empty(), "No results");
            if r["mode"] == "search" && r["type"] == "video" {
                anyhow::ensure!(!p.next.is_empty(), "No continuation");
                r["next"] = p.next.into();
                let more = api.page(&r).await?;
                anyhow::ensure!(
                    more.items
                        .iter()
                        .any(|i| !p.items.iter().any(|j| j.id == i.id)),
                    "No more results"
                );
                println!("Continuation: {}", more.items.len());
            }
            if !p.comments.is_empty() {
                let c = api
                    .page(&json!({"mode":"comments","next":p.comments}))
                    .await?;
                println!("Comments: {}", c.items.len());
                if let Some(i) = c.items.iter().find(|i| !i.continuation.is_empty()) {
                    let replies = api
                        .page(&json!({"mode":"replies","next":i.continuation}))
                        .await?;
                    println!("Replies: {}", replies.items.len());
                    anyhow::ensure!(!replies.items.is_empty(), "No replies");
                }
            }
            Ok::<_, anyhow::Error>(())
        }
        .await;
        if let Err(e) = check {
            println!("{mode} failed: {e}");
            failures.push(mode);
        }
    }
    let s = api.suggest("nasa").await?;
    println!(
        "Suggestions: {}",
        s.as_array().map(Vec::len).unwrap_or_default()
    );
    anyhow::ensure!(failures.is_empty(), "{failures:?}");
    Ok(())
}
