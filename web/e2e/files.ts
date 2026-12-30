import { zipSync } from "fflate";
import { createHash } from "node:crypto";
import { mkdtempSync, readFileSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { DatabaseSync } from "node:sqlite";

/** Made-up files shaped like the ones banks and Actual deliver. */

const PADDING = Buffer.from("28bf4e5e4e758a4164004e56fffa01082e2e00b6d0683e802f0ca9fe6453697a", "hex");
const md5 = (...parts: Buffer[]) => createHash("md5").update(Buffer.concat(parts)).digest();

function rc4(password: Buffer, data: Buffer) {
  const s = Array.from({ length: 256 }, (_, i) => i);
  for (let i = 0, j = 0; i < 256; i++) {
    j = (j + s[i]! + password[i % password.length]!) & 255;
    [s[i], s[j]] = [s[j]!, s[i]!];
  }
  let [i, j] = [0, 0];
  return Buffer.from(data.map((b) => {
    i = (i + 1) & 255;
    j = (j + s[i]!) & 255;
    [s[i], s[j]] = [s[j]!, s[i]!];
    return b ^ s[(s[i]! + s[j]!) & 255]!;
  }));
}

/** A one-page PDF with one text row per line. With `password`, it uses standard 40-bit encryption. */
export function pdf(lines: string[], password?: string): Buffer {
  const step = Math.min(16, 800 / lines.length);
  const text = lines.map((l, i) => `1 0 0 1 40 ${820 - i * step} Tm (${l.replace(/[\\()]/g, "\\$&")}) Tj`).join("\n");
  let content: Buffer = Buffer.from(`BT /F1 10 Tf\n${text}\nET`, "latin1");
  const id = md5(Buffer.from("keel"));
  let encryption = "";
  if (password !== undefined) {
    const user = Buffer.concat([Buffer.from(password, "latin1"), PADDING]).subarray(0, 32);
    const o = rc4(md5(user).subarray(0, 5), user);
    const permissions = Buffer.alloc(4);
    permissions.writeInt32LE(-4);
    const fileKey = md5(user, o, permissions, id).subarray(0, 5);
    content = rc4(md5(fileKey, Buffer.from([4, 0, 0, 0, 0])).subarray(0, 10), content);
    encryption = `<< /Filter /Standard /V 1 /R 2 /P -4 /O <${o.toString("hex")}> /U <${rc4(fileKey, PADDING).toString("hex")}> >>`;
  }
  const objects = [
    "<< /Type /Catalog /Pages 2 0 R >>",
    "<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
    "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>",
    `<< /Length ${content.length} >>\nstream\n${content.toString("latin1")}\nendstream`,
    "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>",
    ...(encryption ? [encryption] : []),
  ];
  let output = "%PDF-1.4\n";
  const offsets = objects.map((object, i) => {
    const offset = output.length;
    output += `${i + 1} 0 obj\n${object}\nendobj\n`;
    return String(offset).padStart(10, "0");
  });
  const table = output.length;
  const hex = `<${id.toString("hex")}>`;
  output += `xref\n0 ${objects.length + 1}\n0000000000 65535 f \n${offsets.map((p) => `${p} 00000 n \n`).join("")}`;
  output += `trailer\n<< /Size ${objects.length + 1} /Root 1 0 R /ID [${hex} ${hex}]${encryption ? " /Encrypt 6 0 R" : ""} >>\nstartxref\n${table}\n%%EOF`;
  return Buffer.from(output, "latin1");
}

/** Always the same bytes: with the time of now inside, the same file would have another hash a moment later. */
const zip = (files: Record<string, Uint8Array>) => Buffer.from(zipSync(files, { mtime: "2026-01-01T12:00:00" }));

const PLUGIN = join(import.meta.dirname, "../../crates/infrastructure/tests/plugin");

export const pluginCard = (fields: Record<string, unknown>): Record<string, unknown> => ({ ...JSON.parse(readFileSync(join(PLUGIN, "plugin.json"), "utf8")), ...fields });

/** The plugin of a made-up bank, with changes in its card. Its statements say in JSON what it has to answer. */
export function plugin(fields: Record<string, unknown> = {}): Buffer {
  return zip({ "plugin.json": Buffer.from(JSON.stringify(pluginCard(fields))), "plugin.wasm": readFileSync(join(PLUGIN, "plugin.wasm")) });
}

export const brokerCard = (fields: Record<string, unknown> = {}): Record<string, unknown> => ({ ...JSON.parse(readFileSync(join(PLUGIN, "investment.json"), "utf8")), ...fields });

/** The one of a made-up platform, that reads statements and brings prices. */
export function broker(fields: Record<string, unknown> = {}): Buffer {
  return zip({ "plugin.json": Buffer.from(JSON.stringify(brokerCard(fields))), "plugin.wasm": readFileSync(join(PLUGIN, "investment.wasm")) });
}

/** A made-up companion: its card and four drawings. */
export function plum(fields: Record<string, unknown> = {}): Buffer {
  const card = { ...JSON.parse(readFileSync(join(PLUGIN, "companion.json"), "utf8")), ...fields };
  return zip({ "plugin.json": Buffer.from(JSON.stringify(card)), "companion.png": readFileSync(join(PLUGIN, "companion.png")) });
}

/** The lines of its PDF. A row per field: none is wider than the page. */
export const statement = (s: object) => ["DEMO BANK", ...JSON.stringify(s, null, 1).split("\n")];

const row = (date: string, description: string, amount: number) => ({ date, description, amount: amount * 100 });

export const DEMO_STATEMENT = statement({
  product: "demo", from: "2026-11-01", to: "2026-11-30", opening_balance: 0,
  account: { final_balance: 181_000_00, rows: [row("2026-11-20", "PAGO UTILITY", -4_000), row("2026-11-15", "COMPRA ALPHA STORE", -15_000), row("2026-11-13", "RECIBISTE DE FIRST BANK", 200_000)] },
});

const traded = (date: string, kind: string, units: string, amount: number) => ({ asset: "DEMO", date, kind, units, amount: amount * 100, fee: 100 });

/** 1.000 dollars at the beginning, 40 bought and 5 sold. The `units` are those it says there were at the end. */
export const brokerStatement = (units = "35") => statement({
  platform: "demo_broker", from: "2026-11-01", to: "2026-11-30", opening_cash: 1_000_00, final_cash: 1_153_00,
  cash: [{ date: "2026-11-04", description: "Deposit", amount: 500_00, kind: "transfer" }],
  assets: [{ code: "DEMO", name: "Demo Corp", kind: "stock", units }],
  operations: [traded("2026-11-05", "buy", "40", 400), traded("2026-11-12", "sell", "5", 55)],
});

const line = (what: object, nature: string, billed = 0, remaining = 0, installment = 1, installments = 1, monthly_rate: string | null = null) =>
  ({ ...what, nature, is_new: installment === 1, billed: billed * 100, remaining: remaining * 100, installment, installments, monthly_rate });

/** Two statements in a row. The purchase in installments appears in both. */
export const CARD_STATEMENTS = [
  statement({
    product: "demo_card", from: "2026-08-31", to: "2026-09-30", opening_balance: 0,
    card: { due: "2026-10-10", minimum: 80_600_00, total: 140_600_00, interest: 600_00, credit_limit: 3_000_000_00, last4: "2222", lines: [
      line(row("2026-09-19", "FURNITURE", -90_000), "purchase", 30_000, 60_000, 1, 3, "1.6667"),
      line(row("2026-09-20", "MERCADO", -50_000), "purchase", 50_000),
      line(row("2026-09-30", "Intereses corrientes", -600), "interest", 600),
    ] },
  }),
  statement({
    product: "demo_card", from: "2026-10-01", to: "2026-10-28", opening_balance: -140_600_00,
    card: { due: "2026-11-10", minimum: 50_900_00, total: 80_900_00, interest: 900_00, credit_limit: 3_000_000_00, last4: "2222", lines: [
      line(row("2026-09-19", "FURNITURE", -90_000), "purchase", 30_000, 30_000, 2, 3, "1.6667"),
      line(row("2026-10-04", "PAGOS POR PSE", 80_600), "payment"),
      line(row("2026-10-11", "DEVOLUCION", 5_000), "refund"),
      line(row("2026-10-13", "CAFE", -25_000), "purchase", 20_000),
      line(row("2026-10-28", "Intereses corrientes", -900), "interest", 900),
    ] },
  }),
];

/** An Actual export with two accounts, a transfer and a split purchase. */
export function actualZip(unique: string): Buffer {
  const folder = mkdtempSync(join(tmpdir(), "keel-actual-"));
  try {
    const path = join(folder, "db.sqlite");
    const db = new DatabaseSync(path);
    db.exec(`
      CREATE TABLE accounts (id TEXT, name TEXT, offbudget INT, sort_order REAL, tombstone INT DEFAULT 0);
      CREATE TABLE category_groups (id TEXT, name TEXT);
      CREATE TABLE categories (id TEXT, name TEXT, cat_group TEXT, is_income INT, tombstone INT DEFAULT 0);
      CREATE TABLE v_payees (id TEXT, name TEXT);
      CREATE TABLE v_transactions (id TEXT, account TEXT, category TEXT, amount INT, payee TEXT,
        imported_payee TEXT, notes TEXT, date INT, transfer_id TEXT, cleared INT,
        starting_balance_flag INT, is_child INT DEFAULT 0, parent_id TEXT, sort_order REAL);
      INSERT INTO accounts VALUES ('a','One ${unique}',0,1,0),('b','Two ${unique}',0,2,0);
      INSERT INTO category_groups VALUES ('g','Daily costs');
      INSERT INTO categories VALUES ('merc','Mercado','g',0,0),('ferr','Hardware ${unique}','g',0,0);
      INSERT INTO v_payees VALUES ('p1','Alpha Store');
      INSERT INTO v_transactions (id,account,category,amount,payee,notes,date,transfer_id,cleared,starting_balance_flag,is_child,parent_id,sort_order) VALUES
        ('ini','a',NULL,50000000,NULL,NULL,20261001,NULL,1,1,0,NULL,0),
        ('div','a',NULL,-5000000,'p1','Big purchase',20261010,NULL,1,0,0,NULL,1),
        ('d1','a','merc',-3000000,'p1',NULL,20261010,NULL,1,0,1,'div',2),
        ('d2','a','ferr',-2000000,'p1','Screws',20261010,NULL,1,0,1,'div',3),
        ('ta','a',NULL,-20000000,NULL,'Move',20261012,'tb',1,0,0,NULL,4),
        ('tb','b',NULL,20000000,NULL,'Move',20261012,'ta',1,0,0,NULL,5);`);
    db.close();
    return zip({ "db.sqlite": readFileSync(path), "metadata.json": Buffer.from("{}") });
  } finally {
    rmSync(folder, { recursive: true, force: true });
  }
}
