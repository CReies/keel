import type { Look } from "../../../api/types/appearance/Look";
import type { LookPieceChange } from "../../../api/types/appearance/LookPieceChange";
import { request, PATIENCE } from "../../../infrastructure/http/client.ts";

export const exchangeLook = (changes: LookPieceChange[]) =>
  changes.length ? request<Look>("PUT", "/look", { changes }, PATIENCE) : request<Look>("GET", "/look", undefined, PATIENCE);
