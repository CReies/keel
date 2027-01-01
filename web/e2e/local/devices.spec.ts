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

test("a category that two devices make apart is only one", async ({ browser }) => {
  const folder = new Folder();
  const [a, b] = (await Promise.all(["a", "b"].map((n) => Device.start(browser, n, folder, START)))) as [Device, Device];
  const account = idOf("account");
  await a.ask("POST", "/accounts", { id: account, name: "North Bank", currency: "COP", charges_gmf: true, kind: "bank", opening_balance: 900_000, opening_date: "2026-10-01" });
  await a.upload();
  await b.download();
  for (const d of [a, b]) {
    d.now += HOUR;
    const { body } = await d.ask("POST", "/categories", { name: d === a ? "Pets" : "pets", kind: "expense", parent_id: null });
    const spent = { date: "2027-03-15", kind: "expense", account_id: account, to_account_id: null, amount: 5000, to_amount: null, category_id: (body as { id: string }).id, description: "Food", note: "", tags: [], charges_gmf: false };
    expect((await d.ask("POST", "/transactions", { id: idOf(`spent on ${d.name}`), ...spent })).ok).toBe(true);
    await d.upload();
  }
  expect(await Promise.all([a.download(), b.download()])).toEqual([0, 0]);
  expect(await a.dump()).toEqual(await b.dump());
  const pets = (await a.read<{ id: string; name: string }[]>("/categories")).filter((c) => /pets/i.test(c.name));
  expect(pets).toHaveLength(1);
  const { transactions } = await a.read<{ transactions: { kind: string; entries: { category_id: string }[] }[] }>("/transactions");
  expect(transactions.filter((t) => t.kind === "expense").map((t) => t.entries[0]!.category_id)).toEqual([pets[0]!.id, pets[0]!.id]);
  await Promise.all([a, b].map((d) => d.close()));
});

test("an automatic one that is undone is recorded again, and only once", async ({ browser }) => {
  const folder = new Folder();
  const [a, b] = (await Promise.all(["a", "b"].map((n) => Device.start(browser, n, folder, START)))) as [Device, Device];
  const [account, id] = [idOf("account"), idOf("rent")];
  await a.ask("POST", "/accounts", { id: account, name: "North Bank", currency: "COP", charges_gmf: true, kind: "bank", opening_balance: 900_000, opening_date: "2026-10-01" });
  const date = "2027-03-16";
  const rent = { id, amount: 5000, name: "Rent", kind: "expense", account_id: account, to_account_id: null, category_id: "vivienda", charges_gmf: false, subscription: false, automatic: true };
  expect((await a.ask("POST", "/schedules", { ...rent, recurrence: { start: date, unit: "month", every: 1, month_end: false, until: null } })).ok).toBe(true);
  await a.upload();
  await b.download();
  for (const d of [a, b]) d.now += 24 * HOUR;
  const spent = async (d: Device) => (await d.read<{ transactions: { id: string; kind: string }[] }>("/transactions")).transactions.filter((t) => t.kind === "expense").map((t) => t.id);
  // Each one by itself, without knowing about the other.
  expect([await a.catchUp(), await b.catchUp()]).toEqual([1, 1]);
  const first = await spent(a);
  expect(await spent(b)).toEqual(first);
  // It is still due: undoing it records another one at once.
  for (const d of [a, b]) {
    expect((await d.ask("DELETE", `/schedules/${id}/occurrences/${date}`)).ok).toBe(true);
    expect(await spent(d)).toHaveLength(1);
  }
  expect(await spent(a)).not.toEqual(first);
  await a.upload();
  await b.upload();
  expect(await Promise.all([a.download(), b.download()])).toEqual([0, 0]);
  expect(await a.dump()).toEqual(await b.dump());
  expect(await spent(b)).toHaveLength(1);
  await Promise.all([a, b].map((d) => d.close()));
});
