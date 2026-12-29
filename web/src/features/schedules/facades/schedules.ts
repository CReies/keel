import { useQuery } from "@tanstack/react-query";
import type { Schedule } from "../../../api/types/schedules/Schedule";
import type { ScheduleData } from "../../../api/types/schedules/ScheduleData";
import { saved } from "../../../infrastructure/query/saved.ts";
import { useWrite } from "../../../infrastructure/query/write.ts";
import { changeSchedule, createSchedule, deleteSchedule, listSchedules, readSchedule, setPrice } from "../services/schedules.ts";

export const schedulesQuery = () => saved(["schedules"], listSchedules);
export const useSchedules = () => useQuery(schedulesQuery());
export const useSchedule = (id: string) => useQuery(saved(["schedule", id], () => readSchedule(id)));

export const useCreateSchedule = () => useWrite(createSchedule);
export const useChangeSchedule = (s: Schedule) => useWrite((d: ScheduleData) => changeSchedule(s, d));
export const useDeleteSchedule = (s: Schedule) => useWrite(() => deleteSchedule(s));
export const useSetPrice = (s: Schedule) => useWrite((d: { amount: number; from: string }) => setPrice(s, d));
