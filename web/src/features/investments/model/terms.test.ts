import { expect, test } from "vitest";
import type { CdtView } from "../../../api/types/investments/CdtView";
import { draftOfTerms, termsErrors, termsOf } from "./terms.ts";

const cdt = {
  name: "CDT 90 días",
  at_maturity: 1_020_000_00,
  terms: { principal: 1_000_000_00, annual: "9.5", opened: "2027-01-10", maturity: "2027-04-10", day_count: "360", payout: "maturity", withholding: "4" },
} as CdtView;

test("a renewed CDT starts when the last one ended, with what it gave and as long", () => {
  expect(draftOfTerms(cdt, true, "2027-04-15")).toMatchObject({ principal: "1.020.000", annual: "9,5", opened: "2027-04-10", maturity: "2027-07-09" });
  // It has not ended yet: it starts today.
  expect(draftOfTerms(cdt, true, "2027-04-01").opened).toBe("2027-04-01");
});

test("editing it without touching anything sends the same terms", () => {
  const draft = draftOfTerms(cdt, false, "2027-04-15");
  expect(termsOf(draft)).toEqual({ ...cdt.terms, annual: "9,5" });
  expect(Object.values(termsErrors(draft, false)).filter(Boolean)).toEqual([]);
});

test("a renewal cannot start with more than what was received", () => {
  const draft = { ...draftOfTerms(cdt, true, "2027-04-15"), principal: "1.020.001" };
  expect(termsErrors(draft, true).capital).toBe("No puede ser más de lo que recibiste.");
  expect(termsErrors({ ...draft, received: "" }, true)).toMatchObject({ capital: undefined, received: "Escribe cuánto recibiste." });
});
