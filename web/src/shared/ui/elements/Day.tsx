import type { ReactNode } from "react";
import { shortDate } from "../../lib/dates.ts";

/** A date, written for people and for machines. */
export const Day = ({ date, children = shortDate(date) }: { date: string; children?: ReactNode }) => <time dateTime={date}>{children}</time>;
