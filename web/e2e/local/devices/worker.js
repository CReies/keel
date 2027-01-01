// The Keel of one device of the test, with the time that the test says.
import init, { Keel, Vault } from "./keel_browser.js";

let at;
const Real = Date;
globalThis.Date = class extends Real {
  constructor(...given) {
    super(...(given.length || at === undefined ? given : [at]));
  }
  static now = () => at ?? Real.now();
};
let keel;
let vault;
let took;

const jobs = {
  async open() {
    await init();
    keel = await Keel.start();
  },
  follow: (name) => keel.follow(name),
  copy: () => keel.copy(),
  copyToShare: () => keel.copy_to_share(),
  wrote: (after) => keel.wrote(after),
  async join(copy, others) {
    const start = performance.now();
    const refused = await keel.join(copy, others);
    took = Math.round(performance.now() - start);
    return refused;
  },
  /** How long the last one lasted, without what the test takes to bring the files here. */
  took: () => took,
  refused: () => keel.refused(),
  forget: (device, number) => keel.forget(device, number),
  catchUp: () => keel.catch_up(),
  lock(phrase) {
    const made = Vault.create(phrase);
    vault = made.vault();
    return made.keyring;
  },
  unlock(keyring, phrase) {
    vault = Vault.unlock(keyring, phrase);
  },
  seal: (name, bytes) => vault.seal(name, bytes),
  unseal: (name, bytes) => vault.open(name, bytes),
  /** A file of that size, as the page sends it. Returns the status. */
  async attach(transaction, id, size) {
    const form = new FormData();
    form.set("id", id);
    const bytes = new Uint8Array(size);
    for (let i = 0; i < size; i += 65_536) crypto.getRandomValues(bytes.subarray(i, i + 65_536));
    form.set("file", new Blob([bytes]), "receipt.pdf");
    const r = new Response(form);
    const a = await keel.answer("POST", `/api/transactions/${transaction}/files`, r.headers.get("content-type"), new Uint8Array(await r.arrayBuffer()));
    return a.status;
  },
  async ask(method, path, body) {
    const a = await keel.answer(method, `/api${path}`, body && "application/json", new TextEncoder().encode(body ?? ""));
    return { status: a.status, body: new TextDecoder().decode(a.body) };
  },
};

let last = Promise.resolve();
addEventListener("message", ({ data: [id, time, job, ...args] }) => {
  last = last.then(async () => {
    at = time;
    try {
      postMessage([id, await jobs[job](...args)]);
    } catch (e) {
      postMessage([id, undefined, String(e?.message ?? e)]);
    }
  });
});
