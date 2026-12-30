// The Keel of one device of the test, with the time that the test says.
import init, { Keel } from "./keel_browser.js";

let at;
const Real = Date;
globalThis.Date = class extends Real {
  constructor(...given) {
    super(...(given.length || at === undefined ? given : [at]));
  }
  static now = () => at ?? Real.now();
};
let keel;

const jobs = {
  async open() {
    await init();
    keel = await Keel.start();
  },
  follow: (name) => keel.follow(name),
  copy: () => keel.copy(),
  wrote: (after) => keel.wrote(after),
  join: (copy, others) => keel.join(copy, others),
  catchUp: () => keel.catch_up(),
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
