import { expect, test } from "vitest";
import { draftOfShare, lastsText, monthsText, readShare, readShares, readStages } from "./model.ts";

test("a share is read as an amount or as a percentage", () => {
  expect(readShare({ by: "amount", text: "1.250.000,5" })).toEqual({ by: "amount", amount: 125_000_050 });
  expect(readShare({ by: "percent", text: "33,3333" })).toEqual({ by: "percent", percent: "33.3333" });
  expect(readShare({ by: "percent", text: "100" })).toEqual({ by: "percent", percent: "100" });
  for (const text of ["", " ", "0", "0,00"]) expect(readShare({ by: "amount", text })).toBeNull();
  for (const text of ["100,1", "101", "1,23456", "x", "-5"]) expect(readShare({ by: "percent", text }), text).toBeUndefined();
  expect(readShare({ by: "amount", text: "-5" })).toBeUndefined();
});

test("what cannot be read stops everything, and what is empty is left out", () => {
  expect(readShares({ a: { by: "amount", text: "10" }, b: { by: "percent", text: "" } })).toEqual([{ account_id: "a", share: { by: "amount", amount: 1000 } }]);
  expect(readShares({ a: { by: "amount", text: "10" }, b: { by: "percent", text: "200" } })).toBeNull();
});

test("a saved share comes back to the form as it was", () => {
  for (const s of [{ by: "amount", amount: 125_000_050 }, { by: "percent", percent: "12.5" }] as const) expect(readShare(draftOfShare(s))).toEqual(s);
});

test("months in words", () => {
  expect([0, 5, 10, 25, 120].map(monthsText)).toEqual(["0 meses", "0,5 meses", "1 mes", "2,5 meses", "12 meses"]);
});

test("how long a fund lasts, in days when it is under a month", () => {
  expect([0, 1, 5, 9, 10, 25].map(lastsText)).toEqual([null, "unos 3 días", "unos 15 días", "unos 27 días", "1 mes", "2,5 meses"]);
});

test("the stages are amounts before the target", () => {
  expect(readStages(["1.000", "", "2.500,5"], 500_000)).toEqual([100_000, 250_050]);
  expect(readStages([], null)).toEqual([]);
  for (const wrong of ["0", "5.000", "x"]) expect(readStages([wrong], 500_000), wrong).toBeNull();
});
