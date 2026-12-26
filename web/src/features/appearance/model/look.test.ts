import { expect, test } from "vitest";
import { ACTIVE, adornmentColors, ADORNMENTS, change, isAdorned, marksOf, NO_LOOK, outfits, pending, receive, sceneOf, toSend, variablesOf, WITH_ADORNMENTS, worn, type LookState } from "./look.ts";
import { THEMES } from "../../../shared/themes.ts";

const KEEL = THEMES[0].id;
const mine = { theme: KEEL, name: "Mío", accent: "#39ff14" };

test("without choosing it is the first theme, as it is", () => {
  const o = worn(NO_LOOK);
  expect([o.id, o.colors]).toEqual([KEEL, {}]);
  expect(variablesOf(o.theme, o.colors)).toEqual({});
});

test("a theme remembers its colors while another one is in use", () => {
  let s = change(NO_LOOK, { [KEEL]: { theme: KEEL, accent: "blue" } }, 1);
  s = change(s, { one: mine, [ACTIVE]: { theme: "one" } }, 2);
  expect(worn(s)).toMatchObject({ id: "one", name: "Mío", mine: true, colors: { accent: "#39ff14" } });
  s = change(s, { one: null, [ACTIVE]: { theme: KEEL } }, 3);
  expect(worn(s).colors).toEqual({ accent: "blue" });
  expect(outfits(s)).toHaveLength(THEMES.length);
});

test("what this version does not know is kept, and the first theme is seen", () => {
  const s = receive(NO_LOOK, NO_LOOK, { one: { theme: "not-yet", name: "Futuro" }, [ACTIVE]: { theme: "one" } });
  expect(worn(s).id).toBe(KEEL);
  expect(s.pieces.one?.value?.name).toBe("Futuro");
  expect(pending(s)).toEqual([]);
});

test("sends how long ago each change was, and only what changed here", () => {
  let s = receive(NO_LOOK, NO_LOOK, { [KEEL]: { theme: KEEL, accent: "plum" } });
  s = change(s, { one: mine }, 1_000);
  s = change(s, { [ACTIVE]: { theme: "one" } }, 4_000);
  expect(toSend(s, 5_000)).toEqual([
    { key: "one", value: mine, ago: 4_000 },
    { key: ACTIVE, value: { theme: "one" }, ago: 1_000 },
  ]);
  // The clock of the device went back in between.
  expect(toSend(s, 0).every((c) => c.ago === 0)).toBe(true);
});

test("what Keel answers wins, except over what changed here meanwhile", () => {
  const sent = change(NO_LOOK, { one: mine, two: mine }, 1);
  const now = change(sent, { two: { ...mine, name: "Otro" } }, 2);
  const s = receive(now, sent, { one: { ...mine, name: "Más nuevo" }, two: mine });
  expect(s.pieces.one?.value?.name).toBe("Más nuevo");
  expect(s.pieces.two?.value?.name).toBe("Otro");
  expect(pending(s).map(([k]) => k)).toEqual(["two"]);
  // The same answer again is not a change.
  const quiet = receive(s, s, { one: mine });
  expect(receive(quiet, quiet, { one: { ...mine } })).toBe(quiet);
  // Removed on another device.
  expect(receive(s, s, {}).pieces).toEqual({});
});

test("a device on its own neither sends nor takes, and catches up later", () => {
  let s: LookState = change({ ...NO_LOOK, sync: false }, { [ACTIVE]: { theme: KEEL } }, 1);
  expect(pending(s)).toEqual([]);
  expect(receive(s, s, { one: mine })).toBe(s);
  s = { ...s, sync: true };
  expect(toSend(s, 11)).toEqual([{ key: ACTIVE, value: { theme: KEEL }, ago: 10 }]);
});

test("the one of the seasons changes with the date, and everything made from it", () => {
  const s = change(NO_LOOK, { one: { theme: "seasons", name: "Mi campo", accent: "blue" }, [ACTIVE]: { theme: "one" } }, 1);
  const on = (date: string) => worn(s, date).theme;
  expect([on("2026-01-10"), on("2026-04-10"), on("2026-07-10"), on("2026-10-10")].map((t) => t.season)).toEqual(["winter", "spring", "summer", "autumn"]);
  expect(new Set(["2026-01-10", "2026-04-10", "2026-07-10", "2026-10-10"].map((d) => on(d).light.paper)).size).toBe(4);
  // A special date has its own adornments, with the colors of its season.
  const [autumn, halloween] = [on("2026-10-10"), on("2026-10-31")];
  expect(halloween.light).toEqual(autumn.light);
  expect(halloween.adornments).not.toEqual(autumn.adornments);
  expect(marksOf(halloween)["data-season"]).toBe("autumn");
  expect(on("2026-10-31")).toBe(halloween);
  expect(sceneOf(halloween, false, "2026-10-31")).toBe("halloween");
});

test("the adornments are off until they are asked for, over any theme", () => {
  expect(isAdorned(NO_LOOK)).toBe(false);
  expect(sceneOf(THEMES[0], false, "2026-12-24")).toBeUndefined();
  let s = change(NO_LOOK, { [ADORNMENTS]: WITH_ADORNMENTS }, 1);
  expect([isAdorned(s), sceneOf(THEMES[0], true, "2026-12-24")]).toEqual([true, "christmas"]);
  // They are not a theme.
  expect(outfits(s)).toHaveLength(THEMES.length);
  expect(toSend(s, 1)).toEqual([{ key: ADORNMENTS, value: { theme: "on" }, ago: 0 }]);
  s = change(s, { [ADORNMENTS]: null }, 2);
  expect(isAdorned(s)).toBe(false);
  expect(Object.keys(adornmentColors(THEMES[0], {}, "dark"))).toEqual(["flake0", "flake1", "strong0", "strong1", "strong2", "strong3", "wood", "flame"]);
});
