import { useQuery } from "@tanstack/react-query";
import { saved } from "../../../infrastructure/query/saved.ts";
import { readRates } from "../services/investments.ts";

/** In force today or on a date. */
export const useRates = (date = "", enabled = true) => useQuery({ ...saved(["rates", date], () => readRates(date)), enabled });
