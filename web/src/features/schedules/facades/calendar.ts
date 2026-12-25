import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { saved } from "../../../infrastructure/query/saved.ts";
import { addDays, today } from "../../../shared/lib/dates.ts";
import { readCalendar } from "../services/schedules.ts";

export const useCalendar = (from: string, to: string) =>
  useQuery({ ...saved(["calendar", from, to], () => readCalendar(from, to)), placeholderData: keepPreviousData });

export const SOON_DAYS = 15;
/** What is due from today. Its key has no dates, to find it the next day without a connection. */
export const soonQuery = () => saved(["soon"], () => readCalendar(today(), addDays(today(), SOON_DAYS)));
export const useSoon = () => useQuery(soonQuery());
