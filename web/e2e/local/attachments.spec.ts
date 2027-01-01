import { expect, test } from "@playwright/test";
import { idOf } from "./devices/act.ts";
import { type Bytes, Device, Folder } from "./devices/device.ts";

const START = 1_805_122_800_000; // March 15, 2027
// To measure with more: FILES=10 MB=8.
const [FILES, MB] = [Number(process.env.FILES ?? 2), Number(process.env.MB ?? 1)];

test("the files of a transaction reach the other device", async ({ browser }) => {
  test.setTimeout(MB > 1 ? 120_000 : 30_000);
  const folder = new Folder();
  const [a, b] = (await Promise.all(["a", "b"].map((n) => Device.start(browser, n, folder, START)))) as [Device, Device];
  const [account, id] = [idOf("account"), idOf("receipt")];
  await a.ask("POST", "/accounts", { id: account, name: "North Bank", currency: "COP", charges_gmf: true, kind: "bank", opening_balance: 900_000, opening_date: "2026-10-01" });
  const expense = { date: "2027-03-15", kind: "expense", account_id: account, to_account_id: null, amount: 5000, to_amount: null, category_id: "comida", description: "Food", note: "", tags: [], charges_gmf: false };
  expect((await a.ask("POST", "/transactions", { id, ...expense })).ok).toBe(true);
  for (let i = 0; i < FILES; i++) expect(await a.call("attach", id, idOf(`file ${i}`), MB * 1024 * 1024)).toBe(200);
  await a.upload();
  expect(await b.download()).toBe(0);
  const size = async (d: Device) => Math.round((await d.call<Bytes>("copy")).base64.length * 0.75 / 1024 / 1024);
  const before = await size(a);
  // What the copy already has does not take up space twice, neither in Drive nor here.
  await a.uploadCopy();
  expect(await a.download()).toBe(0);
  console.log(`${FILES} files of ${MB} MB: joined in ${await b.call<number>("took")} ms, and from a copy in ${await a.call<number>("took")} ms. It took ${before} MB and now ${await size(a)}`);
  expect(await size(a)).toBe(FILES * MB);
  if (MB > 1) return;
  expect(await a.dump()).toEqual(await b.dump());
  const { transactions } = await b.read<{ transactions: { id: string; files: unknown[] }[] }>("/transactions");
  expect(transactions.find((t) => t.id === id)?.files).toHaveLength(FILES);
  await Promise.all([a, b].map((d) => d.close()));
});
