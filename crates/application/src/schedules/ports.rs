use super::*;

pub trait ScheduleReads {
    fn schedules(&self, id: Option<&str>) -> AppResult<Vec<Stored>>;
    fn has_schedule(&self, id: &str) -> AppResult<bool>;
    fn transfer_involves_card(&self, source: &str, target: &str) -> AppResult<bool>;
    fn has_schedule_history(&self, id: &str) -> AppResult<bool>;
}

pub trait ScheduleWrites {
    fn insert_schedule(&self, d: &NewSchedule, today: Date, now: i64) -> AppResult<()>;
    fn edit_schedule(
        &self,
        id: &str,
        d: &ScheduleData,
        automatic_from: Option<String>,
    ) -> AppResult<()>;
    fn replace_schedule_price(&self, id: &str, from: Date, change: Option<i64>) -> AppResult<()>;
    fn change_schedule_status(
        &self,
        id: &str,
        d: &StatusInput,
        stopped_from: Option<String>,
    ) -> AppResult<()>;
    fn remove_schedule(&self, id: &str) -> AppResult<()>;
}
