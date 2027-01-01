import { expect, test } from "@playwright/test";
import { type Folder as Drive, type Mine, Sync, type Vault } from "../../src/infrastructure/drive/sync.ts";
import { idOf } from "./devices/act.ts";
import { type Bytes, Device, Folder } from "./devices/device.ts";

const START = 1_805_122_800_000; // March 15, 2027
const PHRASE = "tres gatos en el balcón";
const based = (b: Uint8Array): Bytes => ({ base64: Buffer.from(b).toString("base64") });
const plain = (b: Bytes) => new Uint8Array(Buffer.from(b.base64, "base64"));

/** What the app does, with the Keel and the vault of that device. */
function syncOf(d: Device, isFirst: boolean, files: Map<string, Uint8Array>) {
  const wrote = async (after: number) => (await d.call<Bytes[]>("wrote", after)).map(plain);
  const mine: Mine = {
    device: d.name,
    isFirst,
    wrote,
    join: (copy, others) => d.call("join", based(copy), others.map(based)),
    copy: async (last) => ((await wrote(last)).length ? undefined : plain(await d.call<Bytes>("copy"))),
  };
  const vault: Vault = {
    seal: async (n, b) => plain(await d.call<Bytes>("seal", n, based(b))),
    open: async (n, b) => plain(await d.call<Bytes>("unseal", n, based(b))),
  };
  const drive: Drive = { names: async () => [...files.keys()], read: async (n) => files.get(n)!, add: async (n, b) => void files.set(n, b), remove: async (n) => void files.delete(n) };
  return new Sync(mine, drive, vault, () => d.now);
}

const expense = (id: string, account_id: string, description: string) => ({
  id, date: "2027-03-14", kind: "expense", account_id, to_account_id: null, amount: 1_450_000, to_amount: null, category_id: "comida", description, note: "", tags: [], charges_gmf: false,
});

test("a device with things from before shares them sealed, and both go on from there", async ({ browser }) => {
  const [a, b] = await Promise.all([Device.start(browser, "a", new Folder(), START, false), Device.start(browser, "b", new Folder(), START + 5000, false)]);
  const bank = idOf("bank");
  const add = async (d: Device, what: string) => expect((await d.ask("POST", "/transactions", expense(idOf(what), bank, what))).ok).toBe(true);
  await a.ask("POST", "/accounts", { id: bank, name: "North Bank", currency: "COP", charges_gmf: false, kind: "bank", opening_balance: 900_000_000, opening_date: "2026-10-01" });
  await add(a, "Before sharing");
  const before = (await a.dump()).filter((l) => l.startsWith("transactions "));
  // With the opening balance.
  expect(before).toHaveLength(2);

  const files = new Map<string, Uint8Array>();
  await a.follow();
  await b.follow();
  const keyring = await a.call<Bytes>("lock", PHRASE);
  await b.call("unlock", keyring, PHRASE);
  const [ofA, ofB] = [syncOf(a, true, files), syncOf(b, false, files)];
  expect(await ofB.run()).toMatchObject({ waiting: true });
  await ofA.run();
  await ofB.run();
  expect((await b.dump()).filter((l) => l.startsWith("transactions "))).toEqual(before);

  await add(b, "From the other one");
  await add(a, "After sharing");
  await ofB.run();
  await ofA.run();
  await ofB.run();
  expect(await b.dump()).toEqual(await a.dump());
  expect((await a.dump()).filter((l) => l.startsWith("transactions "))).toHaveLength(4);

  const everything = Buffer.concat([...files.values()]).toString("latin1");
  for (const secret of ["SQLite", "North Bank", "sharing", "1450000", "/api/"]) expect(everything).not.toContain(secret);
  await Promise.all([a.close(), b.close()]);
});
