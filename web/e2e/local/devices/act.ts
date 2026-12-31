import { createHash } from "node:crypto";
import type { Schedule } from "../../../src/api/types/schedules/Schedule";
import type { Device } from "./device.ts";

/** Always the same luck for the same number. */
export function luck(seed: number) {
  let n = seed * 7919 + 1;
  return () => ((n = (n * 16807) % 2147483647) - 1) / 2147483646;
}

export function idOf(text: string) {
  const h = createHash("sha256").update(text).digest("hex");
  return `${h.slice(0, 8)}-${h.slice(8, 12)}-7${h.slice(13, 16)}-8${h.slice(17, 20)}-${h.slice(20, 32)}`;
}

const DAY = 864e5;
/** The day in Colombia, or another one some days away. */
const day = (at: number, more = 0) => new Date(at - 5 * 3600e3 + more * DAY).toISOString().slice(0, 10);

type Tx = { id: string; version: number; kind: string };
type Versioned = { id: string; version: number };

/** Does one thing of those that a person does. The name of it, and whether Keel took it. */
export async function act(d: Device, random: () => number): Promise<[string, boolean]> {
  const pick = <T>(l: T[]) => l[Math.floor(random() * l.length)]!;
  const money = (max: number) => 100 * (1 + Math.floor(random() * max));
  const id = idOf(`${d.name} ${d.now} ${random()}`);
  const today = day(d.now);
  const accounts = (await d.read<{ id: string; kind: string }[]>("/accounts")).filter((a) => a.kind === "bank");
  const account = pick(accounts).id;
  const { transactions } = await d.read<{ transactions: Tx[] }>("/transactions");
  const categories = (await d.read<{ id: string; name: string }[]>("/categories")).filter((c) => c.name.startsWith("Group"));
  const said = async (name: string, method: string, path: string, body?: object): Promise<[string, boolean]> => [name, (await d.ask(method, path, body)).ok];
  const expense = (id: string) => ({
    id, date: day(d.now, -Math.floor(random() * 40)), kind: "expense", account_id: account, to_account_id: null, amount: money(90_000), to_amount: null,
    category_id: categories.length && random() < 0.4 ? pick(categories).id : "comida", description: `Shop ${Math.floor(random() * 9)}`, note: "", tags: random() < 0.3 ? ["gift"] : [], charges_gmf: random() < 0.3,
  });
  // The newest ones, so that they often touch the same one.
  const recent = transactions.filter((t) => t.kind === "expense").slice(0, 4);
  const what = random();
  // Not always: some have to be left without choosing.
  if (what > 0.98) {
    const refused = JSON.parse(await d.call<string>("refused")) as { device: string; number: number }[];
    if (refused.length) {
      const r = pick(refused);
      await d.call("forget", r.device, r.number);
      return ["choose", true];
    }
  }
  if (what < 0.22 || !recent.length) return said("record", "POST", "/transactions", expense(id));
  if (what < 0.4) {
    const t = pick(recent);
    return said("edit", "PUT", `/transactions/${t.id}`, { ...expense(t.id), version: t.version });
  }
  if (what < 0.46) {
    const t = pick(recent);
    return said("delete", "DELETE", `/transactions/${t.id}?version=${t.version}`);
  }
  if (what < 0.53) return said("category", "POST", "/categories", { name: `Group ${Math.floor(random() * 5)}`, kind: "expense", parent_id: null });
  if (what < 0.59) return said("budget", "PUT", "/budgets", { category_id: "comida", currency: "COP", from: today, amount: money(900_000) });
  if (what < 0.66) return said("goal", "POST", "/goals", { id, name: `Trip ${Math.floor(random() * 99)}`, currency: "COP", kind: "saving", target: money(900_000), months: null, deadline: null });
  if (what < 0.72) {
    const goals = await d.read<Versioned[]>("/goals");
    if (goals.length) {
      const g = pick(goals);
      return said("share", "PUT", `/goals/${g.id}/shares`, { version: g.version, shares: [{ account_id: account, share: { by: "percent", percent: "10" } }] });
    }
  }
  if (what < 0.78) {
    const loans = await d.read<Versioned[]>("/loans");
    if (!loans.length || random() < 0.4) {
      return said("loan", "POST", "/loans", {
        id, name: `Loan ${Math.floor(random() * 99)}`, direction: "borrowed", currency: "COP", amount: 90_000_000, date: day(d.now, -30), annual: null, due: null, installment: null,
        money: { source: "new", transaction_id: idOf(`${id} money`), account_id: account, charges_gmf: false },
      });
    }
    return said("pay", "POST", `/loans/${pick(loans).id}/payments`, {
      money: { source: "new", transaction_id: idOf(`${id} money`), account_id: account, charges_gmf: true }, amount: money(90_000), date: today, interest: 0, interest_id: idOf(`${id} interest`),
    });
  }
  if (what < 0.82) {
    return said("cdt", "POST", "/cdts", {
      id, place: { account_id: idOf(`${id} place`), name: `Place ${id.slice(0, 5)}` }, name: `CDT ${id.slice(0, 5)}`, funding: { transaction_id: idOf(`${id} money`), account_id: account, charges_gmf: false },
      terms: { principal: 100_000_000, annual: "10", opened: today, maturity: day(d.now, 360), day_count: "360", payout: "maturity", withholding: "4" },
    });
  }
  const { schedules } = await d.read<{ schedules: Schedule[] }>("/schedules");
  const open = schedules.filter((s) => s.pending.length || s.next);
  if (what < 0.9 || !open.length) {
    return said("schedule", "POST", "/schedules", {
      // With the same amount as another one, Keel asks before recording it by itself.
      id, amount: 1_000_000 + money(9_000), name: `Rent ${id.slice(0, 5)}`, kind: "expense", account_id: account, to_account_id: null, category_id: "vivienda", charges_gmf: false, subscription: false, automatic: random() < 0.6,
      recurrence: { start: today, unit: "day", every: 1, month_end: false, until: null },
    });
  }
  const s = pick(open);
  if (what > 0.98) return said("forget", "DELETE", `/schedules/${s.id}?version=${s.version}`);
  if (what > 0.96) return said("pause", "PUT", `/schedules/${s.id}/status`, { version: s.version, status: "paused" });
  // The transaction of an answered date has an identifier made by Keel.
  const date = s.pending[0]?.date ?? s.next?.date;
  return said("answer", "PUT", `/schedules/${s.id}/occurrences/${date}`, { action: "record", date: today, amount: 3_100_000, update_price: false });
}
