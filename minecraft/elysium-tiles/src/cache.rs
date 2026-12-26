//! A shared memory cache. If two threads want the same thing, one makes it and the other waits.

use std::collections::HashMap;
use std::hash::Hash;
use std::sync::{Arc, Mutex, OnceLock};

/// Errors travel as text, because every waiting thread gets a copy.
pub type Made<V> = Result<V, String>;

struct Slot<V> {
    value: Arc<OnceLock<Made<V>>>,
    last_used: u64,
}

pub struct Cache<K, V> {
    slots: Mutex<(HashMap<K, Slot<V>>, u64)>,
    keep: usize,
}

impl<K: Hash + Eq + Clone, V: Clone> Cache<K, V> {
    pub fn new(keep: usize) -> Self {
        Cache { slots: Mutex::new((HashMap::new(), 0)), keep }
    }

    pub fn get(&self, key: &K, make: impl FnOnce() -> Made<V>) -> Made<V> {
        let value = {
            let mut guard = self.slots.lock().unwrap();
            let (slots, clock) = &mut *guard;
            *clock += 1;
            if slots.len() >= self.keep && !slots.contains_key(key) {
                // Full: forget the half that has gone unused for longest.
                let mut ages: Vec<u64> = slots.values().map(|s| s.last_used).collect();
                let (_, middle, _) = ages.select_nth_unstable(self.keep / 2);
                let middle = *middle;
                slots.retain(|_, s| s.last_used > middle);
            }
            let slot = slots
                .entry(key.clone())
                .or_insert_with(|| Slot { value: Arc::default(), last_used: 0 });
            slot.last_used = *clock;
            slot.value.clone()
        }; // the lock ends here, so making one thing does not block the others
        let made = value.get_or_init(make).clone();
        if made.is_err() {
            let mut guard = self.slots.lock().unwrap();
            // Forget failures, so the next request tries again.
            if guard.0.get(key).is_some_and(|s| Arc::ptr_eq(&s.value, &value)) {
                guard.0.remove(key);
            }
        }
        made
    }
}
