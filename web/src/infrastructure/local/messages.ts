import type { Result } from "../drive/sync.ts";
import type { Copy } from "../drive/names.ts";
import type { State } from "../drive/sharing.ts";

/** What the page asks its worker, and what it gets back. */
export type Asked =
  | { what: "answer"; method: string; path: string; kind?: string; body?: ArrayBuffer }
  | { what: "copy" }
  | { what: "before" }
  | { what: "refused" }
  | { what: "forget"; device: string; number: number }
  | { what: "restore"; bytes: ArrayBuffer }
  | Sharing;

/** What has to do with the other devices. The token of Google lives in the page and goes with each one. */
export type Sharing =
  | { what: "member" }
  | { what: "state"; token: string }
  | { what: "close"; phrase: string }
  | { what: "begin" }
  | { what: "enter"; token: string; how: { phrase: string } | { code: string } }
  | { what: "sync"; token: string }
  | { what: "copies"; token: string }
  | { what: "openCopy"; token: string; name: string }
  | { what: "leave" }
  | { what: "erase"; token: string };

export type { Copy, Result, State };

export type Answered = { status: number; kind: string; disposition: string; body: Uint8Array<ArrayBuffer> };

export type ToWorker = { id: number } & Asked;
export type FromWorker = { id: number; value: unknown } | { id: number; error: string } | { what: "opened" } | { what: "failed"; error: string } | { what: "recorded" };
