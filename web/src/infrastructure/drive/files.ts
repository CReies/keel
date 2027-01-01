import type { Folder } from "./sync.ts";

const API = "https://www.googleapis.com/drive/v3/files";
const UPLOAD = "https://www.googleapis.com/upload/drive/v3/files";

/** `reason` says what to do: enter again, wait, or tell the person. */
export type DriveReason = "login" | "busy" | "full" | "offline" | "gone" | "other";
export class DriveError extends Error {
  readonly reason: DriveReason;
  constructor(reason: DriveReason, message: string) {
    super(message);
    this.reason = reason;
  }
}

export function reasonOf(status: number, said: string): DriveReason {
  if (status === 401) return "login";
  if (status === 404) return "gone";
  if (/storageQuotaExceeded/.test(said)) return "full";
  if (status === 429 || status >= 500 || /rateLimitExceeded/i.test(said)) return "busy";
  // Without the box of Drive ticked when entering.
  if (/insufficientPermissions|insufficientScopes|ACCESS_TOKEN_SCOPE_INSUFFICIENT/.test(said)) return "login";
  return "other";
}

type Found = { id: string; name: string };

/** The hidden folder that Drive keeps for Keel. The rest of the Drive of the person is out of reach. */
export class DriveFolder implements Folder {
  /** Those with each name, the first that was made before. */
  private readonly ids = new Map<string, string[]>();
  private readonly token: () => string;

  constructor(token: () => string) {
    this.token = token;
  }

  private async call(url: string, options: RequestInit = {}) {
    const headers = { ...(options.headers as Record<string, string>), Authorization: `Bearer ${this.token()}` };
    const r = await fetch(url, { ...options, headers }).catch(() => {
      throw new DriveError("offline", "no connection");
    });
    if (!r.ok) {
      const said = await r.text();
      throw new DriveError(reasonOf(r.status, said), `drive: ${r.status}`);
    }
    return r;
  }

  async names() {
    const found: Found[] = [];
    let page = "";
    do {
      const query = new URLSearchParams({ spaces: "appDataFolder", pageSize: "1000", orderBy: "createdTime", fields: "nextPageToken,files(id,name)", ...(page && { pageToken: page }) });
      const r = (await (await this.call(`${API}?${query}`)).json()) as { files: Found[]; nextPageToken?: string };
      found.push(...r.files);
      page = r.nextPageToken ?? "";
    } while (page);
    this.ids.clear();
    for (const f of found) this.ids.set(f.name, [...(this.ids.get(f.name) ?? []), f.id]);
    return [...this.ids.keys()];
  }

  async read(name: string) {
    const id = this.ids.get(name)?.[0];
    if (!id) throw new DriveError("other", "it is not there");
    return new Uint8Array(await (await this.call(`${API}/${id}?alt=media`)).arrayBuffer());
  }

  async add(name: string, bytes: Uint8Array) {
    const cut = `keel${crypto.randomUUID()}`;
    const about = JSON.stringify({ name, parents: ["appDataFolder"] });
    const head = `--${cut}\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n${about}\r\n--${cut}\r\nContent-Type: application/octet-stream\r\n\r\n`;
    const body = await new Blob([head, bytes as Uint8Array<ArrayBuffer>, `\r\n--${cut}--`]).arrayBuffer();
    const headers = { "Content-Type": `multipart/related; boundary=${cut}` };
    const made = (await (await this.call(`${UPLOAD}?uploadType=multipart&fields=id`, { method: "POST", body, headers })).json()) as { id: string };
    this.ids.set(name, [...(this.ids.get(name) ?? []), made.id]);
  }

  async remove(name: string) {
    for (const id of this.ids.get(name) ?? []) {
      await this.call(`${API}/${id}`, { method: "DELETE" }).catch((e: unknown) => {
        // Another device was removing it too.
        if (!(e instanceof DriveError && e.reason === "gone")) throw e;
      });
    }
    this.ids.delete(name);
  }
}
