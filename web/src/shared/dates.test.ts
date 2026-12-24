import { expect, test } from "vitest";
import { monthOffset, addDays } from "./dates.ts";

test("adds days and months at the boundaries", () => {
  expect(addDays("2028-02-28", 1)).toBe("2028-02-29");
  expect(addDays("2027-01-01", -1)).toBe("2026-12-31");
  expect(monthOffset("2027-03-31", -1)).toBe("2027-02-01");
  expect(monthOffset("2027-12-15", 1)).toBe("2028-01-01");
});
