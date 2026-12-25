import { expect, test } from "vitest";
import { ACTIVE, change, NO_LOOK, outfits, pending, receive, toSend, variablesOf, worn, type LookState } from "./look.ts";
import { THEMES } from "./themes.ts";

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
