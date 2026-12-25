use jiff::{Timestamp, civil::Date, tz::TimeZone};
use std::sync::Arc;

/// The only door to time. Tests replace it with a fixed one.
#[derive(Clone)]
pub struct Clock {
    now: Arc<dyn Fn() -> Timestamp + Send + Sync>,
    zone: TimeZone,
}

impl Clock {
    pub fn system() -> Result<Self, jiff::Error> {
        Self::with(Timestamp::now)
    }

    pub fn with(now: impl Fn() -> Timestamp + Send + Sync + 'static) -> Result<Self, jiff::Error> {
        Ok(Self { now: Arc::new(now), zone: TimeZone::get("America/Bogota")? })
    }

    pub fn today(&self) -> Date {
        (self.now)().to_zoned_datetime(self.zone.clone()).date()
    }

    pub fn seconds(&self) -> i64 {
        (self.now)().as_second()
    }

    pub fn millis(&self) -> i64 {
        (self.now)().as_millisecond()
    }
}
