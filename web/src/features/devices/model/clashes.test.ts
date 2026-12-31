import { expect, test } from "vitest";
import { canApply, type Refused, renewed, transactionOf, written } from "./clashes.ts";

const refused = (more: Partial<Refused>): Refused => ({
  device: "phone", number: 3, at: 0, method: "PUT", path: "/api/transactions/a", data: { version: 1, description: "Shop" }, why: { code: "transaction_changed" }, ...more,
});
const versions = async (_: string, id: string) => (id === "gone" ? undefined : 7);

test("what was written goes over the version of now", async () => {
  expect(await renewed(refused({}), versions)).toEqual({ path: "/transactions/a", data: { version: 7, description: "Shop" } });
  const gone = refused({ method: "DELETE", path: "/api/transactions/a?version=2", data: null });
  expect(await renewed(gone, versions)).toEqual({ path: "/transactions/a?version=7", data: undefined });
});

test("of several transactions, those that are not there any more are left out", async () => {
  const batch = refused({ method: "POST", path: "/api/transactions/batch", data: { transactions: [{ id: "a", version: 1 }, { id: "gone", version: 1 }], change: { action: "delete" } } });
  expect((await renewed(batch, versions)).data).toEqual({ transactions: [{ id: "a", version: 7 }], change: { action: "delete" } });
  expect([transactionOf(batch), written(batch)]).toEqual([undefined, undefined]);
});

test("what did not fail for being old is sent as it was", async () => {
  const taken = refused({ method: "POST", path: "/api/goals", data: { name: "Trip" }, why: { code: "account_archived" } });
  expect(await renewed(taken, versions)).toEqual({ path: "/goals", data: { name: "Trip" } });
});

test("a file cannot be sent again", () => {
  expect(canApply(refused({ method: "POST", path: "/api/transactions/a/files", data: null, why: { code: "transaction_not_found" } }))).toBe(false);
  expect(canApply(refused({ path: "/api/cdts/a", why: { code: "investment_changed" } }))).toBe(false);
  expect(canApply(refused({}))).toBe(true);
});
