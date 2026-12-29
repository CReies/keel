import type { LookPiece } from "../../../api/types/appearance/LookPiece";
import type { LookState } from "../../appearance/model/look.ts";
import { COMPANIONS } from "./companions.ts";
import { isOwn } from "./friends.ts";

/**
 * The eggs somebody found and who keeps their Banker company. They travel with the pieces of the look, that are
 * already of each person and work without a connection. A version that does not know them leaves them alone.
 */
export const EGGS = "eggs";
export const BANKER = "banker";
export const ENOUGH = 5;
export const NOBODY = "none";
export const LONGEST_NAME = 20;

/** `asked` is whether they already chose, even if it was nothing. One of their own may not be there any more. */
export type Company = { asked: boolean; name?: string; companion?: string };

export function eggsOf(s: LookState): number {
  const found = Number(s.pieces[EGGS]?.value?.theme);
  return Number.isInteger(found) ? Math.min(Math.max(found, 0), ENOUGH) : 0;
}
export const isUnlocked = (s: LookState) => eggsOf(s) >= ENOUGH;

export function companyOf(s: LookState): Company {
  const piece = s.pieces[BANKER]?.value;
  if (!piece) return { asked: false };
  const companion = COMPANIONS.some((c) => c.id === piece.theme) || isOwn(piece.theme) ? piece.theme : undefined;
  return { asked: true, ...(piece.name && { name: piece.name }), ...(companion && { companion }) };
}

export const oneMore = (s: LookState): Record<string, LookPiece> => ({ [EGGS]: { theme: String(Math.min(eggsOf(s) + 1, ENOUGH)) } });

export function chosen(name: string, companion: string | undefined): Record<string, LookPiece> {
  const called = name.trim();
  return { [BANKER]: { theme: companion ?? NOBODY, ...(called && { name: called }) } };
}
