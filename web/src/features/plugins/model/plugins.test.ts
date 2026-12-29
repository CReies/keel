import { listed } from "../../../shared/language/listed.ts";
import { expect, test } from "vitest";
import type { OfferedPlugin } from "../../../api/types/plugins/OfferedPlugin";
import type { Plugin } from "../../../api/types/plugins/Plugin";
import { available, doneBy, installAll, summaryOf, withUpdates } from "./plugins.ts";

const offer = (id: string, installed: string | null, update = false): OfferedPlugin => ({
  id, kind: "bank", name: id, version: "1.1.0", author: "Keel", description: "", installed, update, used: false, statements: true, sites: [], new_sites: [],
});
const plugin = (id: string): Plugin => ({
  id, kind: "bank", name: id, version: "1.0.0", author: "Keel", description: "Savings.", source: "official", products: [], notices: [], platforms: [], prices: null,
});

test("what is installed says its new version, and is not offered again", () => {
  const offers = [offer("one", "1.0.0", true), offer("two", "1.1.0"), offer("three", null)];
  expect(withUpdates([plugin("one"), plugin("two"), plugin("mine")], offers).map((x) => x.update?.version)).toEqual(["1.1.0", undefined, undefined]);
  expect(available(offers).map((o) => o.id)).toEqual(["three"]);
});

test("reads as it is said", () => {
  expect(listed(["Nequi", "Nu", "Rappi"])).toBe("Nequi, Nu y Rappi");
  expect([1, 2, 3, 9].map(installAll)).toEqual(["Instalar", "Instalar los 2", "Instalar los 3", "Instalar los 9"]);
  expect(summaryOf(plugin("one"))).toBe("Savings. Versión 1.0.0");
  expect(summaryOf({ description: "", version: "1.0.0", prices: null }, "1.1.0")).toBe("Hay una versión nueva, la 1.1.0");
});

test("one that brings prices says of what, and if its key is missing", () => {
  const prices = (state: "missing" | "saved" | "unreadable") => ({ sites: ["prices.example.com"], example: "DEMO", key: { label: "Token", state } });
  const broker = { ...plugin("broker"), kind: "investment" as const, platforms: ["Demo Broker"], prices: prices("missing") };
  expect(doneBy(broker)).toBe("Lee Demo Broker. Trae precios de códigos como DEMO.");
  expect(doneBy({ ...broker, platforms: [] })).toBe("Trae precios de códigos como DEMO.");
  expect(summaryOf(broker)).toBe("Savings. Falta su clave. Versión 1.0.0");
  expect(summaryOf({ ...broker, prices: prices("unreadable") })).toContain("Falta su clave");
  expect(summaryOf({ ...broker, prices: prices("saved") })).toBe("Savings. Versión 1.0.0");
});
