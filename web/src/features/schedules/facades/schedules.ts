import { useQuery } from "@tanstack/react-query";
import { saved } from "../../../infrastructure/query/saved.ts";
import { listSchedules, readSchedule } from "../services/schedules.ts";

export const schedulesQuery = () => saved(["schedules"], listSchedules);
export const useSchedules = () => useQuery(schedulesQuery());
export const useSchedule = (id: string) => useQuery(saved(["schedule", id], () => readSchedule(id)));
