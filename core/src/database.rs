//! Device library. The tables deliberately have no column for access tokens.
//! One connection is serialized across short transactions, never held across I/O.
use crate::model::{Item, Page, arr, now, str_at, valid_id, video_id};
use crate::recommendations::{self, Signal};
use anyhow::{Result, bail, ensure};
use rusqlite::{Connection, OptionalExtension, Transaction, params};
use serde_json::{Value, json};
use std::path::Path;
use std::sync::Mutex;

pub struct Library(Mutex<Connection>);

fn valid_item(i: &Item) -> bool {
    if i.title.len() > 4096
        || i.author.len() > 2048
        || i.thumbnail.len() > 4096
        || !i.continuation.is_empty()
    {
        return false;
    }
    if i.kind == "local" {
        return i.id.starts_with("content://") && i.id.len() < 4096;
    }
    if i.playable() {
        video_id(&i.id)
    } else {
        valid_id(&i.id) && matches!(i.kind.as_str(), "channel" | "playlist" | "musicCollection")
    }
}
fn sanitize(item: &Item) -> Result<Item> {
    let mut i = item.clone();
    i.continuation.clear();
    i.thumbnail = crate::youtube::parse::picture(&i.thumbnail);
    ensure!(valid_item(&i), "Invalid local item.");
    Ok(i)
}
fn data(i: &Item) -> Result<String> {
    Ok(serde_json::to_string(&sanitize(i)?)?)
}
fn members(c: &Connection, list: &str) -> Result<Vec<Item>> {
    let mut q =
        c.prepare("SELECT item FROM members WHERE name=?1 ORDER BY rowid DESC LIMIT 5000")?;
    Ok(q.query_map([list], |row| row.get::<_, String>(0))?
        .flatten()
        .filter_map(|s| serde_json::from_str(&s).ok())
        .collect())
}
fn samples(c: &Connection) -> Result<Vec<(Item, Signal)>> {
    let mut q = c.prepare("SELECT item,signal FROM activity ORDER BY at DESC LIMIT 10000")?;
    Ok(q.query_map([], |row| {
        Ok((row.get::<_, String>(0)?, row.get::<_, String>(1)?))
    })?
    .flatten()
    .filter_map(|(a, b)| {
        Some((
            serde_json::from_str(&a).ok()?,
            serde_json::from_str(&b).ok()?,
        ))
    })
    .collect())
}
fn queries(c: &Connection) -> Result<Vec<String>> {
    let mut q = c.prepare("SELECT term FROM searches ORDER BY rowid DESC LIMIT 300")?;
    Ok(q.query_map([], |r| r.get::<_, String>(0))?
        .collect::<rusqlite::Result<Vec<_>>>()?)
}
fn lists(c: &Connection) -> Result<Vec<String>> {
    let mut q = c.prepare("SELECT name FROM lists ORDER BY name COLLATE NOCASE")?;
    Ok(q.query_map([], |r| r.get::<_, String>(0))?
        .collect::<rusqlite::Result<Vec<_>>>()?)
}
fn signal(c: &Connection, id: &str) -> Result<Signal> {
    let raw: Option<String> = c
        .query_row("SELECT signal FROM activity WHERE id=?1", [id], |r| {
            r.get(0)
        })
        .optional()?;
    Ok(raw
        .and_then(|s| serde_json::from_str(&s).ok())
        .unwrap_or_default())
}
fn write_signal(c: &Connection, item: &Item, s: &Signal) -> Result<()> {
    c.execute(
        "INSERT OR REPLACE INTO activity(id,item,signal,at) VALUES(?1,?2,?3,?4)",
        params![item.id, data(item)?, serde_json::to_string(s)?, s.at],
    )?;
    Ok(())
}
fn safe_name(name: &str) -> Result<()> {
    ensure!(
        !name.trim().is_empty() && name.len() <= 180 && !name.chars().any(char::is_control),
        "Choose a list name between 1 and 180 bytes."
    );
    Ok(())
}
fn member(c: &Connection, name: &str, i: &Item) -> Result<()> {
    safe_name(name)?;
    if !matches!(
        name,
        "Saved" | "Subscriptions" | "Local files" | "Downloads"
    ) {
        c.execute("INSERT OR IGNORE INTO lists(name) VALUES(?1)", [name])?;
    }
    c.execute(
        "INSERT OR REPLACE INTO members(name,id,item) VALUES(?1,?2,?3)",
        params![name, i.id, data(i)?],
    )?;
    Ok(())
}
fn search(c: &Connection, q: &str) -> Result<()> {
    let q = q.trim();
    if !q.is_empty() && q.len() <= 500 {
        c.execute("INSERT OR REPLACE INTO searches(term) VALUES(?1)", [q])?;
        c.execute("DELETE FROM searches WHERE rowid NOT IN (SELECT rowid FROM searches ORDER BY rowid DESC LIMIT 300)",[])?;
    }
    Ok(())
}

impl Library {
    pub fn new(path: &Path) -> Result<Self> {
        let c = Connection::open(path)?;
        c.execute_batch("PRAGMA foreign_keys=ON; PRAGMA secure_delete=ON; PRAGMA journal_mode=WAL;
        CREATE TABLE IF NOT EXISTS activity(id TEXT PRIMARY KEY,item TEXT NOT NULL, signal TEXT NOT NULL,at INTEGER NOT NULL);
        CREATE TABLE IF NOT EXISTS members(name TEXT,id TEXT,item TEXT NOT NULL,PRIMARY KEY(name,id));
        CREATE TABLE IF NOT EXISTS searches(term TEXT PRIMARY KEY);
        CREATE TABLE IF NOT EXISTS lists(name TEXT PRIMARY KEY);
        CREATE TABLE IF NOT EXISTS pool(id TEXT PRIMARY KEY,item TEXT NOT NULL);
        CREATE TABLE IF NOT EXISTS markers(key TEXT PRIMARY KEY);
        PRAGMA user_version=1;")?;
        Ok(Self(Mutex::new(c)))
    }
    pub fn run(&self, r: &Value) -> Result<Value> {
        let mut c = self
            .0
            .lock()
            .map_err(|_| anyhow::anyhow!("Library unavailable."))?;
        let tx = c.transaction()?;
        let val = self.action(&tx, r)?;
        tx.commit()?;
        if matches!(
            str_at(r, "action"),
            "deleteAll" | "clearHistory" | "clearSearch" | "clearPool"
        ) {
            c.execute_batch("PRAGMA wal_checkpoint(TRUNCATE);")?;
        }
        Ok(val)
    }
    fn action(&self, tx: &Transaction<'_>, r: &Value) -> Result<Value> {
        let action = str_at(r, "action");
        let name = str_at(r, "name");
        let id = str_at(r, "id");
        if matches!(action, "search" | "record" | "pool") && r["private"] == true {
            return Ok(json!({}));
        }
        let c = &**tx;
        match action {
            "migrate" => {
                if c.execute("INSERT OR IGNORE INTO markers(key) VALUES('legacy02')", [])? == 1 {
                    for key in ["Saved", "History"] {
                        for (idx, v) in arr(&r[key]).iter().enumerate().rev() {
                            let id = v[0].as_str().unwrap_or_default();
                            if !video_id(id) {
                                continue;
                            }
                            let i = Item::video(id, v[1].as_str().unwrap_or("YouTube video"));
                            if key == "Saved" {
                                member(c, key, &i)?
                            } else {
                                write_signal(
                                    c,
                                    &i,
                                    &Signal {
                                        at: now() - idx as i64,
                                        plays: 1,
                                        ..Default::default()
                                    },
                                )?;
                            }
                        }
                    }
                }
            }
            "status" => {
                let mut q = c.prepare("SELECT name FROM members WHERE id=?1")?;
                let names = q
                    .query_map([id], |row| row.get::<_, String>(0))?
                    .collect::<rusqlite::Result<Vec<_>>>()?;
                return Ok(json!({"lists":names,"signal":signal(c,id)?}));
            }
            "lists" => return Ok(json!({"names":lists(c)?})),
            "searches" => return Ok(json!({"terms":queries(c)?})),
            "search" => search(c, str_at(r, "q"))?,
            "clearSearch" => {
                c.execute("DELETE FROM searches", [])?;
            }
            "deleteSearch" => {
                c.execute("DELETE FROM searches WHERE term=?1", [str_at(r, "q")])?;
            }
            "create" => {
                safe_name(name)?;
                ensure!(
                    !matches!(
                        name,
                        "Saved"
                            | "Subscriptions"
                            | "Local files"
                            | "Downloads"
                            | "History"
                            | "Liked"
                            | "Continue"
                            | "Disliked"
                            | "For you"
                    ),
                    "This name is reserved."
                );
                ensure!(
                    c.execute("INSERT OR IGNORE INTO lists(name) VALUES(?1)", [name])? == 1,
                    "This list already exists."
                );
            }
            "add" => member(c, name, &serde_json::from_value(r["item"].clone())?)?,
            "remove" => {
                c.execute(
                    "DELETE FROM members WHERE name=?1 AND id=?2",
                    params![name, id],
                )?;
            }
            "clearList" | "deleteList" => {
                c.execute("DELETE FROM members WHERE name=?1", [name])?;
                if action == "deleteList" {
                    c.execute("DELETE FROM lists WHERE name=?1", [name])?;
                }
            }
            "record" | "rate" => {
                let i: Item = serde_json::from_value(r["item"].clone())?;
                let mut s = signal(c, &i.id)?;
                if action == "record" {
                    let played = r["elapsed"].as_i64().unwrap_or(0).clamp(0, 120000);
                    s.watched = s.watched.saturating_add(played);
                    s.position = r["position"].as_i64().unwrap_or(0).max(0);
                    s.duration = r["duration"].as_i64().unwrap_or(0).max(0);
                    if r["started"] == true || s.plays == 0 {
                        s.plays = s.plays.saturating_add(1)
                    }
                    s.skipped = r["skipped"] == true;
                    s.at = now();
                } else {
                    s.rating = r["rating"].as_i64().unwrap_or(0).clamp(-1, 1);
                }
                write_signal(c, &i, &s)?;
            }
            "clearHistory" | "forget" => {
                for (i, s) in samples(c)? {
                    if action == "forget" && i.id != id {
                        continue;
                    }
                    if s.rating != 0 {
                        write_signal(
                            c,
                            &i,
                            &Signal {
                                rating: s.rating,
                                ..Default::default()
                            },
                        )?;
                    } else {
                        c.execute("DELETE FROM activity WHERE id=?1", [i.id])?;
                    }
                }
                if action == "clearHistory" {
                    c.execute("DELETE FROM pool", [])?;
                }
            }
            "pool" => {
                for item in arr(&r["items"]).iter().take(150) {
                    if let Ok(i) = serde_json::from_value::<Item>(item.clone())
                        && i.playable()
                        && i.kind != "local"
                        && valid_item(&i)
                    {
                        c.execute(
                            "INSERT OR REPLACE INTO pool(id,item) VALUES(?1,?2)",
                            params![i.id, data(&i)?],
                        )?;
                    }
                }
                c.execute("DELETE FROM pool WHERE rowid NOT IN (SELECT rowid FROM pool ORDER BY rowid DESC LIMIT 800)",[])?;
            }
            "clearPool" => {
                c.execute("DELETE FROM pool", [])?;
            }
            "list" => {
                let mut p = Page {
                    title: name.into(),
                    source: "On this device".into(),
                    ..Default::default()
                };
                p.items = match name {
                    "History" | "Liked" | "Disliked" | "Continue" => samples(c)?
                        .into_iter()
                        .filter_map(|(mut i, s)| {
                            let show = match name {
                                "Liked" => s.rating > 0,
                                "Disliked" => s.rating < 0,
                                "Continue" => {
                                    s.position >= 5000
                                        && s.duration > s.position.saturating_add(5000)
                                }
                                _ => s.plays > 0,
                            };
                            i.position = s.position;
                            i.length = s.duration;
                            show.then_some(i)
                        })
                        .collect(),
                    "For you" => {
                        p.source = "Local recommendations · On this device".into();
                        let mut q = c.prepare("SELECT item FROM pool ORDER BY rowid DESC")?;
                        let pool = q
                            .query_map([], |row| row.get::<_, String>(0))?
                            .flatten()
                            .filter_map(|s| serde_json::from_str(&s).ok())
                            .collect();
                        recommendations::rank(
                            &samples(c)?,
                            &queries(c)?,
                            &members(c, "Subscriptions")?,
                            pool,
                        )
                    }
                    _ => members(c, name)?,
                };
                return Ok(serde_json::to_value(p)?);
            }
            "deleteAll" => {
                c.execute_batch("DELETE FROM pool; DELETE FROM searches; DELETE FROM members; DELETE FROM lists; DELETE FROM activity;")?;
            }
            "backup" => {
                let mut saved = serde_json::Map::new();
                let mut names = lists(c)?;
                names.extend(["Saved".to_string(), "Subscriptions".to_string()]);
                for n in names {
                    let list = members(c, &n)?
                        .into_iter()
                        .filter(|i| i.kind != "local")
                        .collect::<Vec<_>>();
                    saved.insert(n, serde_json::to_value(list)?);
                }
                return Ok(
                    json!({"version":1,"lists":saved,"searches":queries(c)?,"history":samples(c)?.into_iter().filter(|(i,_)|i.kind!="local").collect::<Vec<_>>()}),
                );
            }
            "restore" => {
                let root = &r["backup"];
                ensure!(
                    root["version"] == 1 && root["lists"].is_object() && root["history"].is_array(),
                    "Invalid backup."
                );
                for (name, values) in root["lists"].as_object().unwrap() {
                    safe_name(name)?;
                    ensure!(
                        !matches!(name.as_str(), "Downloads" | "Local files"),
                        "Invalid list."
                    );
                    if !matches!(name.as_str(), "Saved" | "Subscriptions") {
                        c.execute("INSERT OR IGNORE INTO lists(name) VALUES(?1)", [name])?;
                    }
                    for v in arr(values).iter().rev() {
                        let i: Item = serde_json::from_value(v.clone())?;
                        ensure!(i.kind != "local", "Device-local files cannot be imported.");
                        member(c, name, &i)?;
                    }
                }
                for v in arr(&root["history"]).iter().rev() {
                    let (i, s): (Item, Signal) = serde_json::from_value(v.clone())?;
                    ensure!(i.kind != "local", "Device-local files cannot be imported.");
                    write_signal(c, &i, &s)?;
                }
                for v in arr(&root["searches"])
                    .iter()
                    .rev()
                    .filter_map(Value::as_str)
                {
                    search(c, v)?;
                }
            }
            "import" => {
                let batch = crate::takeout::parse(str_at(r, "format"), str_at(r, "body"), name)?;
                let count = batch.len();
                for entry in batch.into_iter().rev() {
                    use crate::takeout::Entry;
                    match entry {
                        Entry::Term(s) => search(c, &s)?,
                        Entry::List(n, i) => member(c, &n, &i)?,
                        Entry::Watch(i, at) => {
                            let mut s = signal(c, &i.id)?;
                            if at >= s.at {
                                s.at = at;
                                s.plays = s.plays.max(1);
                                write_signal(c, &i, &s)?;
                            }
                        }
                        Entry::Like(i) => {
                            let mut s = signal(c, &i.id)?;
                            s.rating = 1;
                            write_signal(c, &i, &s)?;
                        }
                    }
                }
                return Ok(json!({"count":count}));
            }
            _ => bail!("Unknown library operation."),
        }
        Ok(json!({"ok":true}))
    }
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn migrate_private_restore() {
        let db = Library::new(Path::new(":memory:")).unwrap();
        let item = Item::video("abcdefghijk", "Demo");
        let old = json!({"action":"migrate","Saved":[["abcdefghijk","Demo"]]});
        db.run(&old).unwrap();
        db.run(&json!({"action":"record","item":item,"elapsed":6000,"duration":25000,"position":6000,"private":true})).unwrap();
        let history = json!({"action":"list","name":"Continue"});
        assert_eq!(db.run(&history).unwrap()["items"], json!([]));
        db.run(
            &json!({"action":"record","item":item,"elapsed":6000,"duration":25000,"position":6000}),
        )
        .unwrap();
        let backup = db.run(&json!({"action":"backup"})).unwrap();
        db.run(&json!({"action":"deleteAll"})).unwrap();
        db.run(&old).unwrap();
        let saved = json!({"action":"list","name":"Saved"});
        assert_eq!(db.run(&saved).unwrap()["items"], json!([]));
        db.run(&json!({"action":"restore","backup":backup}))
            .unwrap();
        assert_eq!(db.run(&saved).unwrap()["items"][0]["title"], "Demo");
        assert_eq!(db.run(&history).unwrap()["items"][0]["position"], 6000);
    }
}
