import { listed } from "../../../shared/language/listed.ts";
import type { AssetView } from "../../../api/types/investments/AssetView";
import type { ImportRecord } from "../../../api/types/import/ImportRecord";
import type { OperationStatus } from "../../../api/types/investments/OperationStatus";
import type { PlatformReading } from "../../../api/types/investments/PlatformReading";
import type { PlatformResult } from "../../../api/types/investments/PlatformResult";
import type { PlatformStatements } from "../../../api/types/import/PlatformStatements";
import type { StatedOperation } from "../../../api/types/investments/StatedOperation";
import { pluralize } from "../../../shared/lib/money/money.ts";
import { tr } from "../../../shared/language/tr.ts";

/** The option to create one that does not exist. */
export const NEW = "new";

export const OPERATION_GROUPS: { status: OperationStatus; title: string }[] = [
  { status: "new", title: tr("Operaciones nuevas") },
  { status: "missing_units", title: tr("No entran, faltan unidades") },
  { status: "matches", title: tr("Ya las registraste, se verifican") },
  { status: "skipped", title: tr("Operaciones que no entran") },
  { status: "already_imported", title: tr("Operaciones que ya estaban") },
];

/** What someone changes of what was read. Nothing else is sent different. */
export interface PlatformDraft {
  /** An account, or `NEW`. */
  account: string;
  name: string;
  /** Which one of Keel is each one of the platform, if it was chosen by hand. */
  assets: Record<string, string>;
  skipOperations: number[];
  skipCash: number[];
  separateCash: number[];
}

export const draftOf = (p: PlatformStatements): PlatformDraft => ({ account: p.account_id ?? NEW, name: p.name, assets: {}, skipOperations: [], skipCash: [], separateCash: [] });

/** The identifiers of what may be created. They do not change while it is reviewed. */
export interface NewIds {
  account: string;
  assets: Record<string, string>;
}

export const newIdsOf = (p: PlatformStatements, newId: () => string): NewIds => ({ account: newId(), assets: Object.fromEntries(p.assets.map((a) => [a.code, newId()])) });

/** The one chosen, the one recognized, or the one of the account that has the same name. */
export function assetFor(p: PlatformStatements, draft: PlatformDraft, held: AssetView[], code: string): string {
  const chosen = draft.assets[code];
  if (chosen) return chosen;
  const read = p.assets.find((a) => a.code === code);
  if (draft.account === p.account_id && read?.asset_id) return read.asset_id;
  return held.find((a) => a.name.toLowerCase() === read?.name.toLowerCase())?.id ?? NEW;
}

export function readingOf(p: PlatformStatements, draft: PlatformDraft, held: AssetView[], ids: NewIds): PlatformReading {
  const asset = (code: string) => {
    const id = assetFor(p, draft, held, code);
    return id === NEW ? ids.assets[code]! : id;
  };
  return {
    file: `${p.name}, ${pluralize(p.statements.length, "extracto")}`,
    place: draft.account === NEW ? { account_id: ids.account, name: draft.name.trim(), currency: p.currency } : { account_id: draft.account },
    statements: p.statements,
    assets: p.assets.map((a) => ({ code: a.code, asset_id: asset(a.code), name: a.name })),
    skip_operations: draft.skipOperations,
    skip_cash: draft.skipCash,
    separate_cash: draft.separateCash,
  };
}

/** What it moves of the cash, with its sign. */
export const cashOf = (o: StatedOperation) => (o.kind === "buy" ? -(o.amount + o.fee) : o.amount - o.fee);

export const enters = (r: PlatformResult) => [...r.operations, ...r.cash].filter((x) => x.status === "new").length;

/** "2 movimientos y 3 operaciones". Empty if it created nothing. */
export function createdBy(i: Pick<ImportRecord, "transactions" | "operations">) {
  const parts = [i.transactions && pluralize(i.transactions, "movimiento"), i.operations && pluralize(i.operations, "operación", "operaciones")];
  return listed(parts.filter(Boolean) as string[]);
}
