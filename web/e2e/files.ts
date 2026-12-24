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
  const text = lines.map((l, i) => `1 0 0 1 40 ${780 - i * 16} Tm (${l.replace(/[\\()]/g, "\\$&")}) Tj`).join("\n");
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

export const NEQUI_STATEMENT = [
  "NEQUI S.A.",
  "Estado de cuenta para el período de: 2026/11/01 a 2026/11/30",
  "Saldo anterior $0.00",
  "Saldo actual $181,000.00",
  "20/11/2026 PAGO UTILITY $-4,000.00 $181,000.00",
  "15/11/2026 COMPRA ALPHA STORE $-15,000.00 $185,000.00",
  "13/11/2026 RECIBISTE DE FIRST BANK $200,000.00 $200,000.00",
];

/** Two statements in a row. The purchase in installments appears in both. */
export const CARD_STATEMENTS = [
  [
    "Extracto de tarjeta de crédito app de Rappi", "Número de tarjeta Física 2222", "Desde 31 ago 2026 10 oct 2026", "Hasta 30 sep 2026 *",
    "Cupo total: $3.000.000,00", "Pago total $140.600,00", "Saldo periodo anterior $0,00", "+ Consumos del mes $140.000,00",
    "+ Intereses corrientes $600,00", "+ Intereses corrientes del mes $600,00", "Pago mínimo $80.600,00",
    "Virtual 2026-09-19 FURNITURE $90.000,00 $30.000,00 1 de 3 $60.000,00 1,6667% 21,94%",
    "Fisica 2026-09-20 MERCADO $50.000,00 $50.000,00 1 de 1 $0,00 0,0000% 0,00%",
  ],
  [
    "Extracto de tarjeta de crédito app de Rappi", "Número de tarjeta Física 2222", "Desde 1 oct 2026 10 nov 2026", "Hasta 28 oct 2026 *",
    "Cupo total: $3.000.000,00", "Pago total $80.900,00", "Saldo periodo anterior $140.600,00", "+ Consumos del mes $25.000,00",
    "+ Intereses corrientes $900,00", "+ Intereses corrientes del mes $900,00", "Pago mínimo $50.900,00",
    "Virtual 2026-09-19 FURNITURE $90.000,00 $30.000,00 2 de 3 $30.000,00 1,6667% 21,94%",
    "- 2026-10-04 PAGOS POR PSE $-80.600,00 N/A N/A N/A 0% 0,00%",
    "- 2026-10-11 DEVOLUCION $-5.000,00 N/A N/A N/A 0% 0,00%",
    "Fisica 2026-10-13 CAFE $25.000,00 $20.000,00 1 de 1 $0,00 0,0000% 0,00%",
  ],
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
    return Buffer.from(zipSync({ "db.sqlite": readFileSync(path), "metadata.json": Buffer.from("{}") }));
  } finally {
    rmSync(folder, { recursive: true, force: true });
  }
}
