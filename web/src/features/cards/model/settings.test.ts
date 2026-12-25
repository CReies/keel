import { expect, test } from "vitest";
import { DEFAULT_TERMS } from "./cards.ts";
import { draftOfSettings, settingsErrors, settingsOf } from "./settings.ts";

const settings = {
  version: 3,
  credit_limit: 8_000_000_00,
  last4: "1234",
  terms: { ...DEFAULT_TERMS, cutoff_day: 15, payment: { rule: "days_after" as const, value: 20 }, monthly_fee: 12_500_00, alternative_percent: 60 },
  rates: { purchase: [{ from: "2027-01-01", annual: "25.5" }], advance: [], late: [] },
};

test("saving a card without touching anything sends what it already had", () => {
  const draft = draftOfSettings(settings);
  expect(Object.values(settingsErrors(draft)).filter(Boolean)).toEqual([]);
  const { version: _, ...same } = settings;
  expect(settingsOf(draft)).toEqual(same);
});

test("each payment rule has its own range", () => {
  const draft = { ...draftOfSettings(settings), payment: "45" };
  expect(settingsErrors(draft).payment).toBeUndefined();
  expect(settingsErrors({ ...draft, rule: "day_of_month" }).payment).toBe("Un día entre 1 y 31.");
  expect(settingsErrors({ ...draft, payment: "61" }).payment).toBe("Entre 1 y 60 días.");
});
