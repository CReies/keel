import { afterEach, beforeAll, expect, test, vi } from "vitest";
import { COLOMBIA } from "../shared/lib/region.ts";

/** What the browsers already have: with other names, whoever updates loses what is kept or waiting to be sent. */
const kept = new Map<string, string>();
beforeAll(() => {
  vi.stubGlobal("addEventListener", () => {});
  vi.stubGlobal("localStorage", { getItem: (k: string) => kept.get(k) ?? null, setItem: (k: string, v: string) => kept.set(k, v), removeItem: (k: string) => kept.delete(k) });
});
afterEach(() => vi.useRealTimers());

test("each person has the same database as always", async () => {
  const { db, openOwn } = await import("../infrastructure/storage/db.ts");
  openOwn("someone");
  expect(db().name).toBe("keel-someone");
  expect(db().verno).toBe(2);
  expect(db().tables.map((t) => [t.name, t.schema.primKey.src])).toEqual([["saved", "key"], ["outbox", "id"], ["files", "id"]]);
  expect(db().files.schema.indexes.map((i) => i.src)).toEqual(["transaction_id"]);
});

test("the browser remembers who is in under the same name", async () => {
  const { own, remembered } = await import("../infrastructure/storage/owner.ts");
  own("someone");
  expect(kept.get("keel-user")).toBe("someone");
  expect(remembered()).toBe("someone");
});

test("what is seen without a connection is kept under the same keys", async () => {
  vi.useFakeTimers({ now: new Date("2026-03-15T17:00:00Z"), toFake: ["Date"] });
  const { usualQueries } = await import("./keep.ts");
  const { accountsQuery } = await import("../features/accounts/facades/accounts.ts");
  const { cardQuery } = await import("../features/cards/facades/cards.ts");
  expect([accountsQuery(), ...usualQueries(), cardQuery("x")].map((q) => q.queryKey)).toEqual([
    ["accounts"], ["region"], ["categories"], ["suggestions"], ["cards"], ["schedules"], ["goals"], ["loans"], ["investments"], ["soon"],
    ["budgets", "2026-03-01"], ["summary", "2026-03-01", "2026-03-31", "previous"], ["trends", "2026-03-01"], ["card", "x"],
  ]);
});

test("nothing that is kept waits forever for an answer", async () => {
  const asked: { path: string; limited: boolean }[] = [];
  vi.stubGlobal("fetch", async (path: string, o: RequestInit) => {
    asked.push({ path, limited: o.signal instanceof AbortSignal });
    return Response.json(path.endsWith("/region") ? COLOMBIA : []);
  });
  const { usualQueries } = await import("./keep.ts");
  for (const q of usualQueries()) await q.queryFn();
  expect(asked).toHaveLength(12);
  expect(asked.filter((a) => !a.limited)).toEqual([]);
});
