fn lrc_time(t: &str) -> i32 {
    let p: Vec<&str> = t.split(':').collect();
    let s = match p.len() {
        1 => p[0].parse::<f64>().unwrap_or(0.0) * 1000.0,
        2 => {
            p[0].parse::<f64>().unwrap_or(0.0).trunc() * 60_000.0
                + p[1].parse::<f64>().unwrap_or(0.0) * 1000.0
        }
        3 => {
            p[0].parse::<f64>().unwrap_or(0.0).trunc() * 3_600_000.0
                + p[1].parse::<f64>().unwrap_or(0.0).trunc() * 60_000.0
                + p[2].parse::<f64>().unwrap_or(0.0) * 1000.0
        }
        _ => 0.0,
    };
    s.round() as i32
}

/// `[mm:ss.xx]` tags, and `[mm:ss]` ones in front of the words: (byte range, time text).
fn line_stamps(s: &str) -> Vec<(std::ops::Range<usize>, &str)> {
    stamps(s, '[', ']')
}

/// `<mm:ss.xx>` word stamps.
fn word_stamps(s: &str) -> Vec<(std::ops::Range<usize>, &str)> {
    stamps(s, '<', '>')
}

fn stamps(s: &str, open: char, close: char) -> Vec<(std::ops::Range<usize>, &str)> {
    let digits = |t: &str| !t.is_empty() && t.bytes().all(|b| b.is_ascii_digit());
    let mut out: Vec<(std::ops::Range<usize>, &str)> = Vec::new();
    let mut i = 0;
    // Nothing but line stamps so far. Further on, "[12:30]" is one of the words.
    let mut front = open == '[';
    while let Some(o) = s[i..].find(open) {
        let o = i + o;
        let Some(c) = s[o + 1..].find(close) else {
            break;
        };
        let inner = &s[o + 1..o + 1 + c];
        front &= s[out.last().map_or(0, |(r, _)| r.end)..o].trim().is_empty();
        let is_time = inner.split_once(':').is_some_and(|(m, sec)| {
            digits(m)
                && sec
                    .split_once('.')
                    .map_or(front && digits(sec), |(a, b)| digits(a) && digits(b))
        });
        if is_time {
            out.push((o..o + c + 2, inner));
            i = o + c + 2;
        } else {
            i = o + open.len_utf8();
        }
    }
    out
}
pub fn parse(input: &str) -> serde_json::Value {
    use serde_json::json;
    let mut lines = Vec::new();
    for line in input.lines().take(6000) {
        let ts = line_stamps(line);
        let Some(last) = ts.last() else { continue };
        let body = &line[last.0.end..];
        let stamps = word_stamps(body);
        let mut words = Vec::new();
        let mut at = 0;
        let mut t = lrc_time(ts[0].1);
        for (range, time) in stamps {
            if range.start > at {
                words.push((t, &body[at..range.start]));
            }
            t = lrc_time(time);
            at = range.end;
        }
        if at < body.len() {
            words.push((t, &body[at..]));
        }
        if words.is_empty() {
            continue;
        }
        for (_, stamp) in ts.iter().take(10) {
            let start = lrc_time(stamp);
            lines.push(json!({"at":start,"words":words}));
        }
    }
    lines.sort_by_key(|l| l["at"].as_i64());
    json!(lines)
}
