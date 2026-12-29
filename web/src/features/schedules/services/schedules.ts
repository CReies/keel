import type { Calendar } from "../../../api/types/schedules/Calendar";
import type { NewSchedule } from "../../../api/types/schedules/NewSchedule";
import type { Resolution } from "../../../api/types/schedules/Resolution";
import type { Schedule } from "../../../api/types/schedules/Schedule";
import type { ScheduleData } from "../../../api/types/schedules/ScheduleData";
import type { ScheduleDetail } from "../../../api/types/schedules/ScheduleDetail";
import type { ScheduleList } from "../../../api/types/schedules/ScheduleList";
import type { ScheduleStatus } from "../../../api/types/schedules/ScheduleStatus";
import { read, request } from "../../../infrastructure/http/client.ts";

export const listSchedules = () => read<ScheduleList>("/schedules");
export const readSchedule = (id: string) => read<ScheduleDetail>(`/schedules/${id}`);
export const readCalendar = (from: string, to: string) => read<Calendar>(`/calendar?from=${from}&to=${to}`);

export const createSchedule = (d: NewSchedule) => request<ScheduleDetail>("POST", "/schedules", d);
export const changeSchedule = (s: Schedule, d: ScheduleData) => request<ScheduleDetail>("PUT", `/schedules/${s.id}`, { ...d, version: s.version });
export const deleteSchedule = (s: Schedule) => request<null>("DELETE", `/schedules/${s.id}?version=${s.version}`);
export const setPrice = (s: Schedule, d: { amount: number; from: string }) => request<ScheduleDetail>("PUT", `/schedules/${s.id}/price`, { ...d, version: s.version });
export const setStatus = (s: Schedule, status: ScheduleStatus) => request<ScheduleDetail>("PUT", `/schedules/${s.id}/status`, { version: s.version, status });

/** Answers a date, and opens it again. */
export const answer = (id: string, date: string, r: Resolution) => request<ScheduleDetail>("PUT", `/schedules/${id}/occurrences/${date}`, r);
export const reopen = (id: string, date: string) => request<ScheduleDetail>("DELETE", `/schedules/${id}/occurrences/${date}`);
