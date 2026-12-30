import { expect, test } from "@playwright/test";
import { act, idOf, luck } from "./devices/act.ts";
import { Device, Folder } from "./devices/device.ts";

const HOUR = 3600e3;
const START = 1_805_122_800_000; // March 15, 2027
const EACH = 12;

// It would record every copy that goes by.
test.use({ trace: "off" });

/** Three devices that write without seeing each other, one of them with a slow clock and another one days without a connection. */
for (const seed of [1, 2, 3]) {
  test(`devices that write apart end up with the same, ${seed}`, async ({ browser }) => {
    test.setTimeout(120_000);
    const random = luck(seed);
    const folder = new Folder();
    const [a, b, far] = (await Promise.all(["a", "b", "far"].map((n) => Device.start(browser, n, folder, START)))) as [Device, Device, Device];
    for (const name of ["North Bank", "Cash box"]) {
      const made = await a.ask("POST", "/accounts", { id: idOf(`${seed} ${name}`), name, currency: "COP", charges_gmf: true, kind: "bank", opening_balance: 900_000_000, opening_date: "2026-10-01" });
      expect(made.ok).toBe(true);
    }
    const before = await a.dump();
    await a.upload();
    await a.download();
    // Doing again only what it did leaves exactly what there was.
    expect(await a.dump()).toEqual(before);
    await Promise.all([b.download(), far.download()]);

    const done: Record<string, number> = {};
    let refused = 0;
    for (let round = 1; round <= 4; round++) {
      for (const d of round % 2 ? [a, b] : [a, b, far]) {
        d.now = START + round * 24 * HOUR + (d === b ? -7 * 60e3 : 0);
        done.automatic = (done.automatic ?? 0) + (await d.catchUp());
        for (let i = 0; i < EACH; i++) {
          d.now += Math.floor(random() * 4 * 60e3);
          const [what, ok] = await act(d, random);
          done[ok ? what : `${what}, not taken`] = (done[ok ? what : `${what}, not taken`] ?? 0) + 1;
        }
      }
      await a.upload();
      await b.upload();
      const [fromA, fromB] = await Promise.all([a.download(), b.download()]);
      expect(fromA).toBe(fromB);
      refused = fromA;
      expect(await a.dump()).toEqual(await b.dump());
      // Two copies at the same time.
      if (round === 2) {
        await a.uploadCopy();
        await b.uploadCopy();
      }
    }
    await far.upload();
    const last = await Device.start(browser, "new", folder, far.now);
    const all = [a, b, far, last];
    const counts = await Promise.all(all.map((d) => d.download()));
    expect(new Set(counts).size).toBe(1);
    const [first, ...others] = await Promise.all(all.map((d) => d.dump()));
    for (const other of others) expect(other).toEqual(first);
    // Without conflicts and without automatic ones, that also need the clock of the test, it would prove little.
    expect(refused).toBeGreaterThan(0);
    expect(done.automatic).toBeGreaterThan(0);
    console.log(`seed ${seed}: ${folder.changes.length} changes, ${counts[0]} refused, ${first!.length} rows, ${JSON.stringify(done)}`);
    await Promise.all(all.map((d) => d.close()));
  });
}
