import { expect, test } from "@playwright/test";
import { serveWorker } from "./serve-worker.ts";

const SAID = "Rent 1450000 ".repeat(9);

test("what leaves the device only opens with the phrase or with the code", async ({ page }) => {
  await serveWorker(page, "vault");
  const { took, code, ...rest } = await page.evaluate(
    () =>
      new Promise<Record<string, unknown>>((done, failed) => {
        const worker = new Worker("/vault/worker.js", { type: "module" });
        worker.onmessage = ({ data }) => done(data);
        worker.onerror = (e) => failed(new Error(e.message));
        worker.postMessage(null);
      }),
  );
  expect(code).toMatch(/^([0-9A-Z]{4}-){7}[0-9A-Z]{4}$/);
  expect(rest).toEqual({
    hidden: true, keyringHidden: true, withPhrase: SAID, withCode: SAID, kept: SAID, rephrased: SAID,
    oldPhrase: "wrong", otherPhrase: "wrong", moved: "wrong", short: "short", damaged: "damaged",
  });
  console.log(`the phrase took ${Math.round(Number(took))} ms`);
});
