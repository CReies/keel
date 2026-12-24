import { reportOnline } from "../offline/connection.ts";
import { errorText } from "./errors.ts";
import type { ErrorCode } from "./types/ErrorCode";

export class ApiError extends Error {
  constructor(
    readonly code: ErrorCode["code"] | "offline",
    message: string,
    /** What Keel answered, if it did. */
    readonly detail?: ErrorCode,
  ) {
    super(message);
  }
}

function outOfReach() {
  reportOnline(false);
  return new ApiError("offline", "No hay conexión con Keel. Revisa tu red e intenta de nuevo.");
}

/** With `patience`, in milliseconds, it does not wait longer for an answer. */
export async function request<T>(method: string, path: string, body?: unknown, patience?: number): Promise<T> {
  let r: Response;
  let data: unknown;
  try {
    r = await fetch(`/api${path}`, {
      method,
      ...(patience && { signal: AbortSignal.timeout(patience) }),
      ...(body instanceof FormData
        ? { body }
        : body !== undefined && {
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify(body),
          }),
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
    throw new ApiError(e?.code ?? "internal", (e?.code && errorText(e)) ?? "El servidor no respondió bien. Intenta de nuevo.", e?.code ? e : undefined);
  }
  return data as T;
}

export const messageOf = (e: unknown) =>
  e instanceof ApiError ? e.message : "Algo falló en la aplicación. Recarga la página.";
