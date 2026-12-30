import { reportOnline } from "../offline/connection.ts";
import { ownerId } from "../storage/owner.ts";
import { ApiError, errorText } from "../../shared/lib/errors.ts";
import type { ErrorCode } from "../../api/types/shared/ErrorCode";
import { tr } from "../../shared/language/tr.ts";

/** Beyond this, in milliseconds, it is taken as out of reach. */
export const PATIENCE = 8_000;

function outOfReach() {
  reportOnline(false);
  return new ApiError("offline", tr("No hay conexión con Keel. Revisa tu red e intenta de nuevo."));
}

/** The server, or the Keel of this browser. */
const send = async (path: string, d: RequestInit & { body?: BodyInit }) => (__LOCAL__ ? (await import("../local/keel.ts")).send(path, d) : fetch(path, d));

/** With `patience`, in milliseconds, it does not wait longer for an answer. */
export async function request<T>(method: string, path: string, body?: unknown, patience?: number): Promise<T> {
  let r: Response;
  let data: unknown;
  const isFile = body instanceof FormData || body instanceof Blob;
  const user = ownerId();
  try {
    r = await send(`/api${path}`, {
      method,
      headers: {
        // If the session is of someone else, Keel does nothing.
        ...(user && { "X-Keel-User": user }),
        ...(body !== undefined && !isFile && { "Content-Type": "application/json" }),
      },
      ...(patience && { signal: AbortSignal.timeout(patience) }),
      ...(body !== undefined && { body: isFile ? body : JSON.stringify(body) }),
    });
    const isJson = r.headers.get("Content-Type")?.includes("json");
    // Something else answered: a proxy with Keel stopped, or the login page of a public network.
    if (!isJson && (r.ok || r.status >= 502)) throw outOfReach();
    data = isJson ? await r.json() : null;
  } catch {
    throw outOfReach();
  }
  reportOnline(true);
  if (!r.ok) {
    const e = data as ErrorCode | null;
    throw new ApiError(e?.code ?? "internal", (e?.code && errorText(e)) ?? tr("El servidor no respondió bien. Intenta de nuevo."), e?.code ? e : undefined);
  }
  return data as T;
}

/** Asks for what is also kept on the device: if it takes too long, what was kept is seen instead. */
export const read = <T>(path: string) => request<T>("GET", path, undefined, PATIENCE);
