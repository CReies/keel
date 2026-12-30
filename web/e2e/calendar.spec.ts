import { expect, test, type Page } from "@playwright/test";
import { addDays, dayAndMonth, today } from "../src/shared/lib/dates.ts";
import { createAccount, createExpense, createSchedule, unique } from "./data.ts";

const dayButton = (page: Page, date: string) => page.getByRole("button", { name: new RegExp(`^${dayAndMonth(date)}(:|$)`) });
const dayList = (page: Page) => page.locator("#day");

async function open(page: Page, date: string) {
  await page.goto(`/calendario?mes=${date.slice(0, 7)}`);
  await dayButton(page, date).click();
}

test("what was recorded and what is scheduled are on their days, once each", async ({ page }) => {
  const m = unique();
  const account = await createAccount(page.request, `Month ${m}`, 500_000);
  await createExpense(page.request, account, 12_000, `Bread ${m}`);
  await createSchedule(page.request, account, `Recorded ${m}`, 30_000, { automatic: true });
  const later = addDays(today(), 2);
  await createSchedule(page.request, account, `Coming ${m}`, 45_000, { start: later });

  await page.goto("/calendario");
  // Today is chosen.
  await expect(dayButton(page, today())).toHaveAttribute("aria-pressed", "true");
  const rows = dayList(page).getByRole("listitem");
  await expect(rows.filter({ hasText: `Bread ${m}` })).toContainText("Registrado");
  await expect(rows.filter({ hasText: `Recorded ${m}` })).toHaveCount(1);
  await expect(rows.filter({ hasText: `Recorded ${m}` })).toContainText("Registrado");
  await expect(rows.filter({ hasText: `Coming ${m}` })).toHaveCount(0);

  await open(page, later);
  await expect(dayButton(page, later)).toHaveAttribute("aria-label", /programado/);
  await expect(rows.filter({ hasText: `Coming ${m}` })).toContainText("Programado");
  await rows.filter({ hasText: `Coming ${m}` }).getByRole("link").click();
  await expect(page.getByRole("heading", { level: 1, name: `Coming ${m}` })).toBeVisible();
  // Going back finds the day that was chosen.
  await page.goBack();
  await expect(dayButton(page, later)).toHaveAttribute("aria-pressed", "true");
});

test("a full day says how many more it has and lists all of them", async ({ page, isMobile }) => {
  const m = unique();
  const account = await createAccount(page.request, `Full ${m}`, 500_000);
  const date = isMobile ? "2019-03-12" : "2019-04-12";
  for (const n of [1, 2, 3, 4]) await createExpense(page.request, account, n * 1_000, `Thing ${n} ${m}`, { date });

  await open(page, date);
  await expect(dayButton(page, date)).toHaveAttribute("aria-label", `${dayAndMonth(date)}: 4 registrados`);
  if (!isMobile) await expect(dayButton(page, date)).toContainText("+1 más");
  await expect(dayList(page).getByRole("listitem")).toHaveCount(4);
  await dayList(page).getByRole("button", { name: `Thing 4 ${m}` }).click();
  await expect(page.getByRole("dialog").getByLabel("Descripción")).toHaveValue(`Thing 4 ${m}`);
});

test("a month with more than a page of transactions is complete", { tag: "@server" }, async ({ page }) => {
  const tx = (n: number) => ({ id: `page-${n}`, date: "2018-05-07", kind: "expense", description: `Page ${n}`, note: "", tags: [], version: 1, assistant: false, entries: [], card: null, files: [] });
  await page.route("**/api/transactions?from=2018-05-01*", (r) => {
    const second = new URL(r.request().url()).searchParams.has("before");
    return r.fulfill({ json: { transactions: [tx(second ? 2 : 1)], next: second ? null : "page-1" } });
  });
  await open(page, "2018-05-07");
  await expect(dayList(page).getByRole("listitem")).toHaveCount(2);
});

test("hidden amounts stay hidden in the calendar", async ({ page }) => {
  const m = unique();
  const account = await createAccount(page.request, `Hidden ${m}`, 500_000);
  await createExpense(page.request, account, 7_000, `Secret ${m}`);
  await page.addInitScript(() => localStorage.setItem("keel-amounts", "hidden"));
  await page.goto("/calendario");
  await expect(dayList(page).getByRole("listitem").filter({ hasText: `Secret ${m}` })).toContainText("Monto oculto");
  await expect(dayList(page)).not.toContainText("7.000");
});

const title = (page: Page) => page.getByRole("heading", { level: 1 });
const grid = (page: Page) => page.locator(".month-slide");

const item = (date: string, name: string, amount: number) => ({ date, source: "schedule", id: name, name, kind: "expense", flow: "pay", amount, currency: "COP", status: "upcoming", on_card: false, estimated: false });

/** December 2015 starts on a Tuesday and ends on a Thursday. Each month answers its own. */
async function december(page: Page, neighbours: "answer" | "fail") {
  await page.route("**/api/transactions?from=201*", (r) => r.fulfill({ json: { transactions: [], next: null } }));
  await page.route("**/api/calendar?*", (r) => {
    const from = new URL(r.request().url()).searchParams.get("from");
    if (from === "2015-12-01") return r.fulfill({ json: { overdue: [], items: [], totals: [{ currency: "COP", to_pay: 100_00, to_receive: 0 }] } });
    if (neighbours === "fail") return r.abort();
    const date = from === "2015-11-01" ? "2015-11-30" : "2016-01-02";
    return r.fulfill({ json: { overdue: [], items: [item(date, `Beside ${date}`, 5_000_00)], totals: [{ currency: "COP", to_pay: 5_000_00, to_receive: 0 }] } });
  });
  await page.goto("/calendario?mes=2015-12");
}

test("the days beside the month show what they have, without counting for it, and go there", { tag: "@server" }, async ({ page, isMobile }) => {
  await december(page, "answer");
  const before = dayButton(page, "2015-11-30");
  await expect(before).toHaveAttribute("aria-label", /1 programado/);
  await expect(before).toHaveClass(/outside/);
  await expect(dayButton(page, "2016-01-02")).toHaveAttribute("aria-label", /1 programado/);
  await expect(dayButton(page, "2016-01-03")).toBeVisible();
  if (!isMobile) await expect(before).toContainText("Beside 2015-11-30");
  await expect(page.getByText(/Por pagar/)).toContainText("100");
  await expect(page.getByText(/Por pagar/)).not.toContainText("5.000");
  await expect(page.getByText("Nada en diciembre de 2015.")).toBeVisible();

  await before.press("Enter");
  await expect(title(page)).toHaveText(/noviembre/);
  await expect(dayButton(page, "2015-11-30")).toHaveAttribute("aria-pressed", "true");
  await expect(dayButton(page, "2015-11-30")).toBeFocused();
  await expect(dayList(page)).toContainText("Beside 2015-11-30");
});

test("a month beside that fails does not spoil the shown one", { tag: "@server" }, async ({ page }) => {
  await december(page, "fail");
  await expect(dayButton(page, "2015-11-30")).toBeVisible();
  await expect(page.getByText(/Por pagar/)).toContainText("100");
  await expect(page.getByRole("alert")).toHaveCount(0);
});

test("the wheel over the grid goes to the next and the previous month, one for each turn", async ({ page, isMobile }) => {
  test.skip(isMobile, "A phone has no wheel.");
  await page.goto("/calendario?mes=2014-03");
  await grid(page).hover();
  const still = await page.evaluate(() => scrollY);
  for (const dy of [30, 90, 60, 30, 10]) await page.mouse.wheel(0, dy);
  await expect(title(page)).toHaveText(/abril de 2014/);
  await page.waitForTimeout(300);
  await grid(page).hover();
  await page.mouse.wheel(0, -100);
  await expect(title(page)).toHaveText(/marzo de 2014/);
  expect(await page.evaluate(() => scrollY)).toBe(still);
  // Away from the grid, the page scrolls.
  await page.locator("#day").hover();
  await page.mouse.wheel(0, 300);
  await expect.poll(() => page.evaluate(() => scrollY)).toBeGreaterThan(still);
  await expect(title(page)).toHaveText(/marzo de 2014/);
});

test("a finger over the grid changes the month, and a tap still chooses a day", async ({ page, isMobile }) => {
  test.skip(!isMobile, "Only with a touch screen.");
  await page.goto("/calendario?mes=2014-03");
  await dayButton(page, "2014-03-12").tap();
  await expect(dayButton(page, "2014-03-12")).toHaveAttribute("aria-pressed", "true");
  const touch = await page.context().newCDPSession(page);
  async function swipe(dx: number, dy: number) {
    const box = (await grid(page).boundingBox())!;
    const from = { x: box.x + box.width / 2, y: box.y + box.height / 2 };
    await touch.send("Input.dispatchTouchEvent", { type: "touchStart", touchPoints: [from] });
    for (const step of [0.25, 0.5, 0.75, 1]) await touch.send("Input.dispatchTouchEvent", { type: "touchMove", touchPoints: [{ x: from.x + dx * step, y: from.y + dy * step }] });
    await touch.send("Input.dispatchTouchEvent", { type: "touchEnd", touchPoints: [] });
  }
  for (const [dx, dy, month] of [[0, -150, "abril"], [0, 150, "marzo"], [-150, 0, "abril"], [150, 0, "marzo"]] as const) {
    await swipe(dx, dy);
    await expect(title(page)).toHaveText(new RegExp(month));
  }
});

test("the calendar is right below the transactions in the menu", async ({ page, isMobile }) => {
  test.skip(isMobile, "The bar of the phone does not have it.");
  await page.goto("/calendario");
  await expect(page.getByRole("navigation", { name: "Principal" }).getByRole("link", { name: "Calendario" })).toBeVisible();
  const links = await page.getByRole("navigation", { name: "Principal" }).getByRole("link").allTextContents();
  expect(links[links.indexOf("Movimientos") + 1]).toBe("Calendario");
});

test("the name of a long month fits in one line in every language", { tag: "@server" }, async ({ page }) => {
  await page.setViewportSize({ width: 360, height: 740 });
  for (const language of ["es", "en", "fr", "de", "ru"]) {
    await page.route("**/api/language", (r) => r.fulfill({ json: { language } }));
    await page.addInitScript((l) => localStorage.setItem("keel-language", l), language);
    await page.goto("/calendario?mes=2014-09");
    await expect(page.locator("html")).toHaveAttribute("lang", language);
    await expect(page.locator(".marks")).toBeVisible();
    const lines = await title(page).evaluate((h) => h.getBoundingClientRect().height / parseFloat(getComputedStyle(h).fontSize));
    expect(lines).toBeLessThan(2);
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(360);
    // The arrows stay beside the name, also away from today.
    const tops = await page.locator(".month-head").evaluate((head) => [...head.children].map((c) => c.getBoundingClientRect().top + c.getBoundingClientRect().height / 2));
    expect(Math.abs(tops[0]! - tops[1]!)).toBeLessThan(4);
    await page.screenshot({ path: `test-results/title-${language}.png`, clip: { x: 0, y: 0, width: 360, height: 200 } });
  }
});
