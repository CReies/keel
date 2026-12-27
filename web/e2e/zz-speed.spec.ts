import { test } from "@playwright/test";
test("speed", async ({ page }, info) => {
  test.setTimeout(120_000);
  const put = (theme: string) => page.request.put("/api/look", { data: { changes: [{ key: "active", value: { theme }, ago: 0 }] } });
  const cdp = await page.context().newCDPSession(page);
  const m = (v: number[]) => v.sort((a, b) => a - b)[Math.floor(v.length / 2)]!.toFixed(0);
  for (const theme of (process.env.THEMES ?? "keel").split(",")) {
    await cdp.send("Emulation.setCPUThrottlingRate", { rate: 1 });
    if (theme !== "keel") { const r = await put(theme); if (!r.ok()) throw new Error(await r.text()); await page.goto("/"); await page.waitForTimeout(800); await page.reload(); await page.waitForTimeout(500); }
    await cdp.send("Emulation.setCPUThrottlingRate", { rate: 4 });
    const open: number[] = [], sheet: number[] = [];
    for (let i = 0; i < 9; i++) {
      await page.goto("/");
      open.push(await page.evaluate(() => new Promise<number>((done) => { const look = () => (/\$\s?[\d.]+/.test(document.querySelector("main")?.textContent ?? "") ? requestAnimationFrame(() => done(performance.now())) : requestAnimationFrame(look)); look(); })));
      const button = page.getByRole("button", { name: /^Registrar/ }).first();
      await button.waitFor();
      sheet.push(await button.evaluate((b) => new Promise<number>((done) => { const t = performance.now(); (b as HTMLElement).click(); const look = () => (document.querySelector("[role=dialog] input") ? requestAnimationFrame(() => done(performance.now() - t)) : requestAnimationFrame(look)); look(); })));
    }
    console.log(`SPEED ${process.env.WHICH} ${theme} open ${m(open)} ms, record ${m(sheet)} ms`);
  }
});
