import type { Calendar } from "../../../api/types/Calendar";
import type { ScheduleDetail } from "../../../api/types/ScheduleDetail";
import type { ScheduleList } from "../../../api/types/ScheduleList";
import { read } from "../../../infrastructure/http/client.ts";

export const listSchedules = () => read<ScheduleList>("/schedules");
export const readSchedule = (id: string) => read<ScheduleDetail>(`/schedules/${id}`);
export const readCalendar = (from: string, to: string) => read<Calendar>(`/calendar?from=${from}&to=${to}`);
