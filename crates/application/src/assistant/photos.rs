use std::collections::HashMap;
/// The photos of the conversation, which the model names by their number: the first one is 1.
pub struct Photos {
    pub list: Vec<Photo>,
}

pub struct Photo {
    pub file: String,
    pub message: String,
    /// It came after the last proposal, so it may be of the next one.
    pub waiting: bool,
}

impl Photos {
    /// The numbers of those of each message, as the model reads them: "photo 1" or "photos 1, 2".
    pub fn labels(&self) -> HashMap<&str, String> {
        let mut labels: HashMap<&str, String> = HashMap::new();
        for (i, p) in self.list.iter().enumerate() {
            labels
                .entry(&p.message)
                .and_modify(|l| *l = format!("{}, {}", l.replacen("photo ", "photos ", 1), i + 1))
                .or_insert_with(|| format!("photo {}", i + 1));
        }
        labels
    }

    /// Those that go with a proposal. If the model does not say, those of this message or, without
    /// any, those that came since the last proposal, together with those it already had.
    pub fn choose(&self, said: Option<&[i64]>, current: &str, mut had: Vec<String>) -> Vec<String> {
        let numbered = |n: &i64| self.list.get(usize::try_from(*n).ok()?.checked_sub(1)?);
        let said: Vec<_> = said.unwrap_or_default().iter().filter_map(numbered).collect();
        let chosen = if said.is_empty() {
            let own: Vec<_> = self.list.iter().filter(|p| p.message == current).collect();
            if own.is_empty() { self.list.iter().filter(|p| p.waiting).collect() } else { own }
        } else {
            had.clear();
            said
        };
        for p in chosen {
            if !had.contains(&p.file) {
                had.push(p.file.clone());
            }
        }
        had
    }
}
