//! Optional on-device ranking. Input consists of items already seen by this
//! installation, including imports, with no outbound request.
use crate::model::{Item, now};
use std::collections::{HashMap, HashSet};
use unicode_normalization::UnicodeNormalization;

#[derive(Default, Clone, serde::Serialize, serde::Deserialize)]
#[serde(default)]
pub struct Signal {
    pub at: i64,
    pub watched: i64,
    pub duration: i64,
    pub skipped: bool,
    pub rating: i64,
    pub plays: i64,
    pub position: i64,
}

fn words(text: &str) -> HashSet<String> {
    let text: String = text.nfkc().collect::<String>().to_lowercase();
    text.split(|c: char| !c.is_alphanumeric())
        .filter(|s| {
            (3..=48).contains(&s.len())
                && !matches!(
                    *s,
                    "the"
                        | "and"
                        | "for"
                        | "this"
                        | "that"
                        | "with"
                        | "you"
                        | "from"
                        | "video"
                        | "official"
                        | "shorts"
                )
        })
        .take(24)
        .map(str::to_owned)
        .collect()
}

fn creator(i: &Item) -> String {
    if i.channel.is_empty() {
        i.author.to_lowercase()
    } else {
        i.channel.clone()
    }
}
fn recency(time: i64, days: f64) -> f64 {
    if time <= 0 {
        return 0.0;
    }
    1.0 / (1.0 + now().saturating_sub(time).max(0) as f64 / (days * 86400.))
}

pub fn rank(
    samples: &[(Item, Signal)],
    queries: &[String],
    subs: &[Item],
    mut pool: Vec<Item>,
) -> Vec<Item> {
    let mut creators = HashMap::<String, f64>::new();
    let mut topics = HashMap::<String, f64>::new();
    let mut exclude = HashSet::new();
    for (i, s) in samples {
        if !i.playable() {
            continue;
        }
        let completion = if s.duration > 0 {
            (s.watched as f64 / s.duration as f64).clamp(0., 1.)
        } else {
            0.
        };
        let credit = if s.skipped {
            -1.0
        } else {
            0.15 + completion + (s.watched as f64 / 600000.).clamp(0., 1.)
        };
        let raw =
            credit * (1. + (s.plays.max(0) as f64).ln_1p()) + s.rating.clamp(-1, 1) as f64 * 4.;
        let weight = raw * (0.2 + 0.8 * recency(s.at, 20.));
        if s.rating < 0 || s.plays > 0 || s.skipped || s.watched > 0 {
            exclude.insert(i.id.clone());
        }
        let key = creator(i);
        if !key.is_empty() {
            *creators.entry(key).or_default() += weight;
        }
        for w in words(&i.title) {
            *topics.entry(w).or_default() += weight;
        }
    }
    for (idx, q) in queries.iter().take(50).enumerate() {
        for w in words(q) {
            *topics.entry(w).or_default() += 1.5 / (1. + idx as f64 * 0.12);
        }
    }
    for c in subs {
        if !c.id.is_empty() {
            *creators.entry(c.id.clone()).or_default() += 4.5;
        }
        if !c.title.is_empty() {
            *creators.entry(c.title.to_lowercase()).or_default() += 2.5;
        }
    }
    let mut scores = HashMap::new();
    pool.retain(|i| i.playable() && i.kind != "local" && exclude.insert(i.id.clone()));
    for i in &pool {
        let w = words(&i.title);
        let topic = w
            .iter()
            .map(|k| topics.get(k).copied().unwrap_or_default())
            .sum::<f64>()
            / (w.len().max(1) as f64).sqrt();
        let affinity = creators.get(&creator(i)).copied().unwrap_or(0.);
        scores.insert(
            i.id.clone(),
            topic + affinity + 1.8 * recency(i.published, 7.),
        );
    }
    pool.sort_by(|a, b| scores[&b.id].total_cmp(&scores[&a.id]));
    // Limit consecutive items from a single source while alternatives remain.
    let mut output = Vec::new();
    let mut last: Option<String> = None;
    while !pool.is_empty() && output.len() < 100 {
        let at = last
            .as_ref()
            .and_then(|previous| pool.iter().position(|i| creator(i) != *previous))
            .unwrap_or(0);
        let item = pool.remove(at);
        last = Some(creator(&item)).filter(|key| !key.is_empty());
        output.push(item);
    }
    output
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn discovery_breaks_long_runs_of_one_channel() {
        let mut pool: Vec<_> = (0..12)
            .map(|i| {
                let mut item = Item::video(&format!("{i:011}"), "Astronomy");
                item.channel = "A".into();
                item
            })
            .collect();
        let mut discovery = Item::video("bbbbbbbbbbb", "Other");
        discovery.channel = "B".into();
        pool.push(discovery);
        let ranked = rank(&[], &["Astronomy".into()], &[], pool);
        assert_eq!(ranked[0].channel, "A");
        assert_eq!(ranked[1].channel, "B");
    }
    #[test]
    fn excludes_watched_and_prefers_interests() {
        let mut a = Item::video("aaaaaaaaaaa", "Astronomy");
        a.channel = "UC1".into();
        let mut b = a.clone();
        b.id = "bbbbbbbbbbb".into();
        let c = Item::video("ccccccccccc", "Unrelated");
        let history = vec![(
            a.clone(),
            Signal {
                at: now(),
                watched: 60000,
                duration: 60000,
                rating: 1,
                ..Default::default()
            },
        )];
        let ranked = rank(&history, &[], &[], vec![c, a, b.clone()]);
        assert_eq!(ranked.len(), 2);
        assert_eq!(ranked[0].id, b.id);
    }
    #[test]
    fn dislikes_and_duplicate_candidates() {
        let a = Item::video("aaaaaaaaaaa", "abc");
        assert!(
            rank(
                &[(
                    a.clone(),
                    Signal {
                        rating: -1,
                        ..Default::default()
                    }
                )],
                &[],
                &[],
                vec![a.clone()]
            )
            .is_empty()
        );
        assert_eq!(rank(&[], &[], &[], vec![a.clone(), a]).len(), 1);
    }
}
