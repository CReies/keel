import { expect, test } from "vitest";
import type { OfferedPlugin } from "../../../api/types/OfferedPlugin";
import type { Plugin } from "../../../api/types/Plugin";
import { available, installAll, listed, summaryOf, withUpdates } from "./plugins.ts";

const offer = (id: string, installed: string | null, update = false): OfferedPlugin => ({
  id, kind: "bank", name: id, version: "1.1.0", author: "Keel", description: "", installed, update, used: false,
});
const plugin = (id: string): Plugin => ({
  id, kind: "bank", name: id, version: "1.0.0", author: "Keel", description: "Savings.", source: "official", products: [], notices: [],
});

test("what is installed says its new version, and is not offered again", () => {
  const offers = [offer("one", "1.0.0", true), offer("two", "1.1.0"), offer("three", null)];
  expect(withUpdates([plugin("one"), plugin("two"), plugin("mine")], offers).map((x) => x.update)).toEqual(["1.1.0", undefined, undefined]);
  expect(available(offers).map((o) => o.id)).toEqual(["three"]);
});

test("reads as it is said", () => {
  expect(listed(["Nequi", "Nu", "Rappi"])).toBe("Nequi, Nu y Rappi");
  expect([1, 2, 3, 9].map(installAll)).toEqual(["Instalar", "Instalar los dos", "Instalar los tres", "Instalar todos"]);
  expect(summaryOf(plugin("one"))).toBe("Savings. Versión 1.0.0");
  expect(summaryOf({ description: "", version: "1.0.0" }, "1.1.0")).toBe("Hay una versión nueva, la 1.1.0");
});
