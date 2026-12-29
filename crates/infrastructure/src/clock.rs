use jiff::{Timestamp, civil::Date, tz::TimeZone};
use std::sync::{Arc, PoisonError, RwLock};

/// The only door to time. Tests replace it with a fixed one.
#[derive(Clone)]
pub struct Clock {
    now: Arc<dyn Fn() -> Timestamp + Send + Sync>,
    /// Where its person lives. All the copies of a clock move together.
    zone: Arc<RwLock<TimeZone>>,
}

impl Clock {
    pub fn system() -> Result<Self, jiff::Error> {
        Self::with(Timestamp::now)
    }

    pub fn with(now: impl Fn() -> Timestamp + Send + Sync + 'static) -> Result<Self, jiff::Error> {
        let zone = Arc::new(RwLock::new(TimeZone::get("America/Bogota")?));
        Ok(Self { now: Arc::new(now), zone })
    }

    /// Another one with the same time, to be moved on its own.
    pub fn in_zone(&self, zone: &str) -> Self {
        let own = Self { now: self.now.clone(), zone: Arc::new(RwLock::new(self.zone())) };
        own.move_to(zone);
        own
    }

    pub fn move_to(&self, zone: &str) {
        match TimeZone::get(zone) {
            Ok(zone) => *self.zone.write().unwrap_or_else(PoisonError::into_inner) = zone,
            Err(x) => tracing::error!(error = %x, "unknown time zone"),
        }
    }

    fn zone(&self) -> TimeZone {
        self.zone.read().unwrap_or_else(PoisonError::into_inner).clone()
    }

    pub fn today(&self) -> Date {
        (self.now)().to_zoned_datetime(self.zone()).date()
    }

    pub fn seconds(&self) -> i64 {
        (self.now)().as_second()
    }

    pub fn millis(&self) -> i64 {
        (self.now)().as_millisecond()
    }
}
