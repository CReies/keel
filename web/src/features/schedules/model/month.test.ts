import { expect, test } from "vitest";
import type { CalendarItem } from "../../../api/types/schedules/CalendarItem";
import type { Transaction } from "../../../api/types/transactions/Transaction";
import { dayLabel, entriesOf, readShown } from "./month.ts";

const item = (name: string, date: string, status: CalendarItem["status"]): CalendarItem => ({
  date, source: "schedule", id: name, name, kind: "expense", flow: "pay", amount: 100, currency: "COP", status, on_card: false, estimated: false,
});
const transaction = (id: string, date: string, kind: Transaction["kind"] = "expense"): Transaction => ({
  id, date, kind, description: id, note: "", tags: [], version: 1, assistant: false, card: null, files: [],
  entries: [{ account_id: "a", amount: -100, role: "main", category_id: null, date: null, verified: false }],
});

test("joins what is recorded and what is scheduled, without seeing anything twice", () => {
  const items = [item("Rent", "2027-01-05", "recorded"), item("Gym", "2027-01-05", "upcoming"), item("Power", "2027-01-05", "due")];
  const list = entriesOf(items, [transaction("Rent", "2027-01-05"), transaction("Opening", "2027-01-05", "opening")], [], []);
  expect(list.map((e) => [e.name, e.state])).toEqual([["Power", "due"], ["Gym", "upcoming"], ["Rent", "recorded"]]);
  expect(dayLabel("2027-01-05", list)).toBe("5 de enero: 1 por confirmar, 1 programado, 1 registrado");
  expect(dayLabel("2027-01-06", [])).toBe("6 de enero");
});

test("reads the month and the day of the address, and ignores what is not a date", () => {
  expect(readShown("?dia=2027-03-09", "2027-01-05")).toEqual({ month: "2027-03-01", day: "2027-03-09" });
  expect(readShown("?mes=2027-03", "2027-01-05")).toEqual({ month: "2027-03-01", day: undefined });
  expect(readShown("?dia=soon&mes=2027-13", "2027-01-05")).toEqual({ month: "2027-01-01", day: undefined });
});
