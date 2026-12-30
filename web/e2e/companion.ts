import AxeBuilder from "@axe-core/playwright";
import { expect, type Browser, type Page, type PlaywrightWorkerArgs } from "@playwright/test";
import { addPerson, createAccount, createExpense, put } from "./data.ts";

export type Piece = { theme: string; name?: string };
type Someone = { page: Page; look: () => Promise<Record<string, Piece>>; another: () => Promise<Page> };

/** Somebody of their own: what they find is not of the others. */
export async function someone(page: Page, browser: Browser, playwright: PlaywrightWorkerArgs["playwright"], baseURL: string, pieces: Record<string, Piece> = {}, options: Parameters<Browser["newContext"]>[0] = {}): Promise<Someone> {
  const { api } = await addPerson(page.request, playwright, baseURL);
  const account = await createAccount(api, "North Bank", 900_000);
  await createExpense(api, account, 25_000, "Lunch");
  const changes = Object.entries(pieces).map(([key, value]) => ({ key, value, ago: 0 }));
  if (changes.length) await put(api, "/look", { changes });
  const { cookies } = await api.storageState();
  const another = async () => (await browser.newContext({ baseURL, viewport: page.viewportSize(), ...options, storageState: { cookies, origins: [] } })).newPage();
  const look = async () => ((await (await api.get("/api/look")).json()) as { pieces: Record<string, Piece> }).pieces;
  return { page: await another(), look, another };
}
export const pet = (page: Page) => page.locator(".companion canvas");
export const door = (page: Page) => page.locator(".companion-door");
export const accessible = async (page: Page) => expect((await new AxeBuilder({ page }).withTags(["wcag2a", "wcag2aa", "wcag21aa", "wcag22aa"]).analyze()).violations.map((v) => `${v.id}: ${v.nodes.map((n) => n.target).join(" | ")}`)).toEqual([]);
export const at = async (page: Page) => (await pet(page).boundingBox())!;
export const noOverflow = async (page: Page) => expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBe(0);
/** Whether what is seen is drawn, and not an empty square. */
export const isDrawn = (page: Page) => pet(page).evaluate((c: HTMLCanvasElement) => c.getContext("2d")!.getImageData(0, 0, c.width, c.height).data.some((v) => v > 0));
