/** What the page asks its worker, and what it gets back. */
export type Asked =
  | { what: "answer"; method: string; path: string; kind?: string; body?: ArrayBuffer }
  | { what: "copy" }
  | { what: "before" }
  | { what: "restore"; bytes: ArrayBuffer };

export type Answered = { status: number; kind: string; disposition: string; body: Uint8Array<ArrayBuffer> };

export type ToWorker = { id: number } & Asked;
export type FromWorker = { id: number; value: unknown } | { id: number; error: string } | { what: "opened" } | { what: "failed"; error: string } | { what: "recorded" };
