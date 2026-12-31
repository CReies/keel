/** Keel itself, away from the page so that it never stops it. */
import init, { Keel } from "keel-browser";
import { isSharing, share } from "./share.ts";
import type { Answered, Asked, FromWorker, Sharing, ToWorker } from "./messages.ts";

const EVERY = 5 * 60_000;
const say = (m: FromWorker) => postMessage(m);

/** The tab that had the files before may take a moment to leave them. */
async function start(tries = 20): Promise<Keel> {
  try {
    return await Keel.start();
  } catch (e) {
    if (!tries) throw e;
    await new Promise((f) => setTimeout(f, 100));
    return start(tries - 1);
  }
}

/** The automatic ones that arrived. If it fails, the next round tries again. */
const catchUp = (keel: Keel) => keel.catch_up().catch(() => 0);

async function open() {
  await init();
  const keel = await start();
  await catchUp(keel);
  setInterval(() => void inTurn(() => catchUp(keel)).then((n) => n && say({ what: "recorded" })), EVERY);
  return keel;
}

async function doIt(keel: Keel, d: Exclude<Asked, Sharing>): Promise<unknown> {
  if (d.what === "copy") return keel.copy();
  if (d.what === "before") return keel.before();
  if (d.what === "refused") return keel.refused();
  if (d.what === "forget") return keel.forget(d.device, d.number);
  if (d.what === "restore") return keel.restore(new Uint8Array(d.bytes));
  const a = await keel.answer(d.method, d.path, d.kind, new Uint8Array(d.body ?? new ArrayBuffer(0)));
  const answered: Answered = { status: a.status, kind: a.kind, disposition: a.disposition, body: a.body };
  a.free();
  return answered;
}

const textOf = (e: unknown) => (e instanceof Error ? e.message : String(e));

// One at a time and in order, as they were asked: what one writes is never taken for part of another.
let last: Promise<unknown> = Promise.resolve();
function inTurn<T>(f: () => Promise<T>): Promise<T> {
  const mine = last.then(f);
  last = mine.catch(() => {});
  return mine;
}

const opened = inTurn(open);
opened.then(
  () => say({ what: "opened" }),
  (e: unknown) => say({ what: "failed", error: textOf(e) }),
);

addEventListener("message", ({ data }: MessageEvent<ToWorker>) => {
  if (isSharing(data)) {
    share(data, (f) => inTurn(async () => f(await opened))).then(
      (value) => say({ id: data.id, value }),
      (e: unknown) => say({ id: data.id, error: textOf(e) }),
    );
    return;
  }
  inTurn(async () => doIt(await opened, data)).then(
    (value) => say({ id: data.id, value }),
    (e: unknown) => say({ id: data.id, error: textOf(e) }),
  );
});
