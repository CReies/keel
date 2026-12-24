import { expect, test } from "vitest";
import { newId } from "./id.ts";

test("creates valid UUID v7s ordered by time", () => {
  const [a, b] = [newId(1_805_122_800_000), newId(1_805_122_800_001)];
  expect(a).toMatch(/^[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/);
  expect(a.slice(0, 13).replace("-", "")).toBe((1_805_122_800_000).toString(16).padStart(12, "0"));
  expect(a < b).toBe(true);
});
