import { expect, test } from "vitest";
import type { AssetView } from "../../../api/types/investments/AssetView";
import type { PlatformStatements } from "../../../api/types/import/PlatformStatements";
import { assetFor, cashOf, createdBy, draftOf, NEW, newIdsOf, readingOf } from "./platforms.ts";

const asset = (code: string, asset_id: string | null = null) => ({ code, name: `${code} Corp`, kind: "stock" as const, asset_id });
const platform = (account_id: string | null): PlatformStatements => ({
  platform: "demo_broker", name: "Demo Broker", currency: "USD", account_id, duplicates: 0, gaps: [], statements: [], assets: [asset("ONE", account_id && "known"), asset("TWO")],
});
const held = [{ id: "by-name", name: "two corp" }] as AssetView[];
let n = 0;
const ids = (p: PlatformStatements) => newIdsOf(p, () => `new-${++n}`);

test("what is not in Keel is created, always with the same identifiers", () => {
  const p = platform(null);
  const own = ids(p);
  const body = readingOf(p, draftOf(p), [], own);
  expect(body.place).toEqual({ account_id: own.account, name: "Demo Broker", currency: "USD" });
  expect(body.assets.map((a) => a.asset_id)).toEqual([own.assets.ONE, own.assets.TWO]);
  expect(readingOf(p, { ...draftOf(p), skipCash: [1] }, [], own).assets).toEqual(body.assets);
});

test("what was recognized is only of its own account", () => {
  const p = platform("account");
  const draft = draftOf(p);
  expect(readingOf(p, draft, held, ids(p)).place).toEqual({ account_id: "account" });
  expect(["ONE", "TWO"].map((code) => assetFor(p, draft, held, code))).toEqual(["known", "by-name"]);
  expect(assetFor(p, { ...draft, account: "other" }, [], "ONE")).toBe(NEW);
  expect(assetFor(p, { ...draft, assets: { TWO: NEW } }, held, "TWO")).toBe(NEW);
});

test("the commission always takes away", () => {
  const o = { asset: "ONE", date: "2027-01-05", units: "1", amount: 100, fee: 5 };
  expect((["buy", "sell", "dividend"] as const).map((kind) => cashOf({ ...o, kind }))).toEqual([-105, 95, 95]);
});

test("says what an import created", () => {
  expect(createdBy({ transactions: 2, operations: 1 })).toBe("2 movimientos y 1 operación");
  expect(createdBy({ transactions: 0, operations: 3 })).toBe("3 operaciones");
  expect(createdBy({ transactions: 0, operations: 0 })).toBe("");
});
