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

const jobs = {
  async open() {
    await init();
    keel = await Keel.start();
  },
  follow: (name) => keel.follow(name),
  copy: () => keel.copy(),
  wrote: (after) => keel.wrote(after),
  join: (copy, others) => keel.join(copy, others),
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
