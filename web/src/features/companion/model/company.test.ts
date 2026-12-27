import { expect, test } from "vitest";
import { change, NO_LOOK, outfits, worn } from "../../appearance/model/look.ts";
import { chosen, companyOf, eggsOf, ENOUGH, isUnlocked, oneMore } from "./company.ts";

test("the fifth egg is the last one", () => {
  let s = NO_LOOK;
  for (let i = 1; i <= ENOUGH; i++) {
    expect(isUnlocked(s)).toBe(false);
    s = change(s, oneMore(s), i);
    expect(eggsOf(s)).toBe(i);
  }
  expect(isUnlocked(s)).toBe(true);
  expect(eggsOf(change(s, oneMore(s), 9))).toBe(ENOUGH);
});

test("only the name, only the companion or nothing", () => {
  const after = (...c: Parameters<typeof chosen>) => companyOf(change(NO_LOOK, chosen(...c), 1));
  expect(companyOf(NO_LOOK)).toEqual({ asked: false });
  expect(after(" Nube ", undefined)).toEqual({ asked: true, name: "Nube" });
  expect(after("", "dragon")).toEqual({ asked: true, companion: "dragon" });
  expect(after("  ", undefined)).toEqual({ asked: true });
});

test("they are not themes, and what a newer version keeps does not break this one", () => {
  const s = change(NO_LOOK, { ...oneMore(NO_LOOK), ...chosen("Nube", "calico") }, 1);
  expect(outfits(s).map((o) => o.name)).not.toContain("Nube");
  expect(worn(s)).toEqual(worn(NO_LOOK));
  const newer = change(NO_LOOK, { eggs: { theme: "golden" }, banker: { theme: "unicorn", name: "Nube" } }, 1);
  expect([eggsOf(newer), companyOf(newer)]).toEqual([0, { asked: true, name: "Nube" }]);
});
