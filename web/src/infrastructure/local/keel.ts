import type { SessionStatus } from "../../api/types/session/SessionStatus";
import type { Answered, Asked, Copy, FromWorker, Result, State } from "./messages.ts";
import { keepOnce } from "./kept.ts";
import { setPlace } from "./place.ts";

type Waiting = { done: (value: unknown) => void; failed: (e: Error) => void };

let worker: Worker | undefined;
/** What is asked while the tab waits for its turn is answered when it has it. */
let turn = Promise.withResolvers<Worker>();
let count = 0;
const waiting = new Map<number, Waiting>();
let changed = () => {};
/** When what is on screen may be old: Keel wrote something by itself, or another tab did. */
export const onChanged = (f: () => void) => void (changed = f);
let wrote = () => {};
/** When the person writes something, that the other devices do not have yet. */
export const onWrite = (f: () => void) => void (wrote = f);
/** Whether another tab may have written since this one was open. */
let isBack = false;

function hear({ data }: MessageEvent<FromWorker>) {
  if ("what" in data) {
    if (data.what === "recorded") changed();
    else {
      if (data.what === "failed") console.error("Keel could not open:", data.error);
      setPlace(data.what === "opened" ? "here" : "failed");
    }
    if (data.what === "opened" && isBack) changed();
    return;
  }
  const asked = waiting.get(data.id);
  waiting.delete(data.id);
  if ("error" in data) asked?.failed(new Error(data.error));
  else asked?.done(data.value);
}

function stop(why: "elsewhere" | "failed") {
  worker?.terminate();
  worker = undefined;
  setPlace(why);
  turn.promise.catch(() => {});
  turn.reject(new Error(why));
  for (const { failed } of waiting.values()) failed(new Error(why));
  waiting.clear();
}

/** Opens Keel in this tab. With `steal`, the one that had it lets it go. */
export function openHere(steal = false) {
  setPlace("opening");
  if (steal) turn = Promise.withResolvers();
  isBack = steal;
  const hold = (lock: Lock | null) => {
    if (!lock) return stop("elsewhere");
    worker = new Worker(new URL("./worker.ts", import.meta.url), { type: "module" });
    worker.addEventListener("message", hear);
    worker.addEventListener("error", () => stop("failed"));
    turn.resolve(worker);
    // Kept for as long as the tab lives.
    return new Promise<void>(() => {});
  };
  void navigator.locks.request("keel", steal ? { steal } : { ifAvailable: true }, hold).catch(() => stop("elsewhere"));
}

async function ask<T>(asked: Asked, transfer: Transferable[] = []): Promise<T> {
  const mine = await turn.promise;
  if (mine !== worker) throw new Error("closed");
  return new Promise<T>((done, failed) => {
    const id = ++count;
    waiting.set(id, { done: done as (value: unknown) => void, failed });
    mine.postMessage({ id, ...asked }, transfer);
  });
}

/** There is nobody to ask for a password: the one who opens this browser. */
const SESSION: SessionStatus = { configured: true, active: true, user: { id: "local", name: "", admin: false }, version: __VERSION__ };

/** Keel writes them by itself when it opens: with only them there is nothing to lose yet. */
const PREFERENCES = ["/api/language", "/api/region"];

/** What `fetch` would bring from a server. */
export async function send(path: string, { method = "GET", body }: { method?: string; body?: BodyInit } = {}): Promise<Response> {
  if (path === "/api/session") return Response.json(SESSION);
  // The browser itself puts together the files of a form.
  const packed = body === undefined ? undefined : new Response(body);
  const kind = typeof body === "string" ? "application/json" : packed?.headers.get("Content-Type");
  const bytes = await packed?.arrayBuffer();
  const a = await ask<Answered>({ what: "answer", method, path, ...(kind && { kind }), ...(bytes && { body: bytes }) }, bytes ? [bytes] : []);
  if (method !== "GET" && a.status < 400 && !PREFERENCES.includes(path)) keepOnce();
  if (method !== "GET" && a.status < 400) wrote();
  const headers = { "Content-Type": a.kind, "Content-Disposition": a.disposition };
  return new Response(a.body.length ? a.body : null, { status: a.status, headers });
}

export const copy = () => ask<Uint8Array<ArrayBuffer>>({ what: "copy" });
/** The one from before the last big change, if there was one. */
export const copyBefore = () => ask<Uint8Array<ArrayBuffer> | undefined>({ what: "before" });
export async function restore(file: Blob) {
  const bytes = await file.arrayBuffer();
  await ask({ what: "restore", bytes }, [bytes]);
}

/** What could not be done after what another device did, as JSON. */
export const refusedChanges = () => ask<string>({ what: "refused" });
/** The person chose: the other devices have to know it too. */
export async function forgetRefused(device: string, number: number) {
  await ask({ what: "forget", device, number });
  wrote();
}

export const isMember = () => ask<boolean>({ what: "member" });
export const sharingState = (token: string) => ask<State>({ what: "state", token });
/** The recovery code. Nothing leaves the device until `beginSharing`. */
export const closeWith = (phrase: string) => ask<string>({ what: "close", phrase });
export const beginSharing = () => ask<void>({ what: "begin" });
export const enterSharing = (token: string, how: { phrase: string } | { code: string }) => ask<void>({ what: "enter", token, how });
export const synchronize = (token: string) => ask<Result>({ what: "sync", token });
/** The copies that the devices left in Drive. */
export const driveCopies = (token: string) => ask<Copy[]>({ what: "copies", token });
export const openDriveCopy = (token: string, name: string) => ask<Uint8Array<ArrayBuffer>>({ what: "openCopy", token, name });
export const leaveSharing = () => ask<void>({ what: "leave" });
export const eraseDrive = (token: string) => ask<void>({ what: "erase", token });
