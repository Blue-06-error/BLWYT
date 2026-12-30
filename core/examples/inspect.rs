//! Re-run the parser against local, untracked, anonymous response captures.
use aeri_core::youtube::parse;
fn main() {
    let dir = std::env::args()
        .nth(1)
        .expect("provide a directory of guest responses");
    for name in [
        "search",
        "shortsReal",
        "playlists",
        "channels",
        "channel",
        "playlist",
        "next",
        "comments",
        "music",
        "musicHome",
        "musicCharts",
        "musicExplore",
        "home",
    ] {
        use std::io::Read;
        eprintln!("Opening {name}");
        let mut file =
            std::fs::File::open(std::path::Path::new(&dir).join(format!("{name}.json"))).unwrap();
        let mut data = Vec::new();
        eprintln!("Opened {name}");
        file.read_to_end(&mut data).unwrap();
        eprintln!("Read {name} {}", data.len());
        let v = serde_json::from_slice(&data).unwrap();
        eprintln!("Decoded");
        let p = parse::parse(&v, name);
        eprintln!("Parsed");
        println!(
            "{name}: {} items, more={}, replies={}, sorts={}, owner={}, comments={}, first={:?}",
            p.items.len(),
            !p.next.is_empty(),
            p.items
                .iter()
                .filter(|x| !x.continuation.is_empty())
                .count(),
            p.sorts.len(),
            !p.channel.is_empty(),
            !p.comments.is_empty(),
            p.items
                .first()
                .map(|i| (&i.kind, &i.author, &i.duration, !i.thumbnail.is_empty()))
        );
        if name != "home" {
            assert!(!p.items.is_empty());
        }
        if name == "next" {
            assert!(!p.comments.is_empty() && !p.title.is_empty());
        }
        if name == "comments" {
            assert!(p.items.iter().any(|i| !i.continuation.is_empty()));
        }
    }
}
