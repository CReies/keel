import { useQuery } from "@tanstack/react-query";
import { saved } from "../../../infrastructure/query/saved.ts";
import { useWrite } from "../../../infrastructure/query/write.ts";
import { readRates, refreshPrices, saveRate } from "../services/investments.ts";

/** In force today or on a date. */
export const useRates = (date = "", enabled = true) => useQuery({ ...saved(["rates", date], () => readRates(date)), enabled });
export const useSaveRate = () => useWrite(saveRate);
export const useRefreshPrices = () => useWrite(refreshPrices);
