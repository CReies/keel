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

test("a month with more than a page of transactions is complete", async ({ page }) => {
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
