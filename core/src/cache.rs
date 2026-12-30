//! A small volatile cache. Only public guest responses belong here.
use crate::model::Page;
use std::collections::VecDeque;
use std::sync::Mutex;
use std::time::{Duration, Instant};

#[derive(Default)]
pub struct Cache(Mutex<VecDeque<(String, Instant, Page)>>);
impl Cache {
    pub fn get(&self, key: &str) -> Option<Page> {
        self.0
            .lock()
            .ok()?
            .iter()
            .find(|(id, t, _)| id == key && t.elapsed() < Duration::from_secs(300))
            .map(|x| x.2.clone())
    }
    pub fn put(&self, key: String, page: Page) {
        if let Ok(mut q) = self.0.lock() {
            q.retain(|(id, t, _)| *id != key && t.elapsed() < Duration::from_secs(300));
            if q.len() >= 12 {
                q.pop_front();
            }
            q.push_back((key, Instant::now(), page));
        }
    }
    pub fn clear(&self) {
        if let Ok(mut q) = self.0.lock() {
            q.clear()
        }
    }
}
