import AxeBuilder from "@axe-core/playwright";
import { expect, test, type Page } from "@playwright/test";
import { today } from "../src/shared/lib/dates.ts";
import { newId } from "../src/shared/lib/id.ts";
import { addPerson, balance, createAccount, createExpense, put, unique } from "./data.ts";

const MODEL = () => process.env.KEEL_MODEL!;
const setUp = (page: Page, extra: object = {}) =>
  put(page.request, "/assistant", {
    provider: "compatible", url: MODEL(), model: "made-up", key: "made-up-key", reads_images: true,
    price: { input: 100_000, cached: 10_000, output: 500_000 },
    voice: { url: MODEL(), model: "listener", price: 4_500 }, monthly_limit: 5_000_000, keep_days: null, accepted: true, ...extra,
  });
const say = async (page: Page, text: string) => {
  await page.getByLabel("Mensaje", { exact: true }).fill(text);
  await page.getByRole("button", { name: "Enviar" }).click();
};
const cards = (page: Page) => page.locator(".proposal");
const noOverflow = (page: Page) => page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
async function review(page: Page, name: string) {
  expect(await noOverflow(page)).toBe(0);
  // Halfway through its entrance, a notice has less contrast.
  await page.waitForFunction(() => document.getAnimations().every((a) => a.playState !== "running"));
  expect((await new AxeBuilder({ page }).analyze()).violations).toEqual([]);
  await page.screenshot({ path: `screenshots/${test.info().project.name}-${name}.png` });
}
/** A drawn receipt: nothing in it is real. */
const receipt = (page: Page) =>
  page.evaluate(() => {
    const c = document.createElement("canvas");
    [c.width, c.height] = [600, 900];
    const x = c.getContext("2d")!;
    x.fillStyle = "#fff";
    x.fillRect(0, 0, 600, 900);
    x.fillStyle = "#222";
    x.font = "40px monospace";
    ["CORNER SHOP", "", "Bread     8.000", "Milk      6.500", "", "TOTAL    14.500"].forEach((t, i) => x.fillText(t, 60, 120 + i * 70));
    return c.toDataURL("image/png").split(",")[1]!;
  });

test("sets the assistant up from the settings", async ({ page }) => {
  await page.route("**/api/assistant", async (route) => {
    if (route.request().method() !== "GET") return route.fallback();
    const r = await route.fetch();
    await route.fulfill({ response: r, json: { ...(await r.json()), settings: null, ready: false, listens: false } });
  });
  await page.goto("/banker");
  await expect(page.getByText("Usa un modelo de un proveedor que eliges tú")).toBeVisible();
  await review(page, "banker-off");
  await page.getByRole("link", { name: "Configurar el Banker" }).click();
  await expect(page.getByLabel("Modelo", { exact: true })).toHaveValue("gpt-6-luna");
  await expect(page.getByLabel("Tope al mes, en dólares")).toHaveValue("5");
  await page.getByRole("button", { name: "Guardar", exact: true }).click();
  await expect(page.getByText("Pega la clave.")).toBeVisible();
  await expect(page.getByText("Hace falta tu permiso para usarlo.")).toBeVisible();
  await review(page, "banker-settings");

  await page.getByLabel("Proveedor").selectOption("Anthropic");
  await expect(page.getByLabel("Modelo", { exact: true })).toHaveValue("claude-opus-5-6");
  await expect(page.getByLabel("Clave para la voz, de api.openai.com")).toBeVisible();
  await page.getByLabel("Proveedor").selectOption("Otro compatible con OpenAI");
  await page.getByLabel("Dirección del servicio").fill("http://192.168.1.1");
  await page.getByLabel("Modelo", { exact: true }).fill("made-up");
  await page.getByLabel("Clave", { exact: true }).fill("made-up-key");
  await page.getByLabel("Usar notas de voz").uncheck();
  await page.getByLabel(/^Acepto que lo que le escriba/).check();
  await page.getByRole("button", { name: "Guardar", exact: true }).click();
  await expect(page.getByText("Esa dirección no está entre los proveedores permitidos.")).toBeVisible();
  await page.getByLabel("Dirección del servicio").fill(MODEL());
  await page.unroute("**/api/assistant");
  await page.getByRole("button", { name: "Guardar", exact: true }).click();
  await expect(page.getByLabel("Mensaje", { exact: true })).toBeVisible();
  await expect(page.getByRole("button", { name: "Grabar una nota de voz" })).toHaveCount(0);
});

test("a model of the network needs neither a key nor a price", async ({ page }) => {
  await setUp(page);
  await put(page.request, "/assistant/services", { urls: [] });
  await page.goto("/asistente");
  await page.getByLabel("Proveedor").selectOption("Modelo local");
  await page.getByText("Direcciones de modelos locales").click();
  await page.getByLabel("Nueva dirección").fill("https://example.com/v1");
  await page.getByRole("button", { name: "Agregar dirección" }).click();
  await expect(page.getByText(/^Solo se admiten direcciones de tu propia red/)).toBeVisible();
  await page.getByLabel("Nueva dirección").fill("http://127.0.0.1:9");
  await page.getByRole("button", { name: "Agregar dirección" }).click();
  await expect(page.getByLabel("Dirección del modelo")).toHaveValue("http://127.0.0.1:9/v1");
  await page.getByLabel("Modelo", { exact: true }).fill("small");
  await expect(page.getByLabel("Tope al mes, en dólares")).toHaveCount(0);
  await expect(page.getByText(/^Nada sale de tu red/)).toBeVisible();
  await review(page, "banker-local");
  await page.getByRole("button", { name: "Guardar", exact: true }).click();
  await expect(page.getByText(/^Usas un modelo de tu red/)).toBeVisible();
  await page.getByText("Direcciones de modelos locales").click();
  await page.getByRole("button", { name: "Quitar 127.0.0.1:9" }).click();
  await expect(page.getByRole("button", { name: "Quitar 127.0.0.1:9" })).toHaveCount(0);
  await setUp(page);
});

test("a message becomes a transaction only when confirmed, and can be corrected", async ({ page }) => {
  const m = unique();
  await setUp(page);
  await createAccount(page.request, `Wallet ${m}`, 100_000);
  await page.goto("/");
  await page.getByRole("link", { name: "Banker" }).click();
  await say(page, `Lunch ${m} 25000 from Wallet ${m}`);
  await expect(page.getByText("Revisa y confirma.")).toBeVisible();
  await expect(cards(page)).toContainText(/Gasto.*25\.000.*Lunch.*Wallet.*Comida.*Hoy/s);
  expect(await balance(page, `Wallet ${m}`)).toBe(100_000);
  await expect(page).toHaveURL(/\/banker\?c=/);

  await say(page, "no, 22000");
  await expect(cards(page)).toHaveCount(2);
  await expect(cards(page).first()).toContainText("Corregido más abajo");
  await expect(cards(page).last()).toContainText("22.000");
  await review(page, "banker-correction");
  await cards(page).last().getByRole("button", { name: "Confirmar" }).click();
  await expect(cards(page).last()).toContainText("Guardado");
  expect(await balance(page, `Wallet ${m}`)).toBe(78_000);

  // Also after confirming it: the same transaction changes, and it can go back.
  await say(page, "no, 30000");
  await expect(cards(page)).toHaveCount(3);
  await expect(cards(page).last()).toContainText("Al confirmar, cambia el que ya guardaste.");
  await review(page, "banker-saved-correction");
  await cards(page).last().getByRole("button", { name: "Confirmar" }).click();
  await expect(cards(page).nth(1)).toContainText("Corregido más abajo");
  expect(await balance(page, `Wallet ${m}`)).toBe(70_000);
  await cards(page).last().getByRole("button", { name: "Dejarlo como estaba" }).click();
  await expect(cards(page).nth(1)).toContainText("Guardado");
  expect(await balance(page, `Wallet ${m}`)).toBe(78_000);

  // The same again: it warns, and it can be edited before confirming.
  await say(page, `Lunch ${m} 22000 from Wallet ${m}`);
  await expect(cards(page)).toHaveCount(4);
  await expect(cards(page).last()).toContainText(/Puede estar repetido.*Lunch/s);
  await page.getByText("Ojo, se parece a uno que ya existe.").scrollIntoViewIfNeeded();
  await review(page, "banker-repeated");
  await cards(page).last().getByRole("button", { name: "Editar" }).click();
  const sheet = page.getByRole("dialog", { name: "Revisar propuesta" });
  await sheet.getByLabel("Monto en pesos").fill("3000");
  await sheet.getByLabel("Descripción").fill(`Coffee ${m}`);
  await sheet.getByRole("button", { name: "Confirmar gasto" }).click();
  await expect(sheet).toHaveCount(0);
  await expect(cards(page).last()).toContainText(/3\.000.*Coffee.*Guardado/s);
  expect(await balance(page, `Wallet ${m}`)).toBe(75_000);
  await cards(page).last().getByRole("button", { name: "Deshacer" }).click();
  await expect(cards(page).last()).toContainText("Eliminado");
  expect(await balance(page, `Wallet ${m}`)).toBe(78_000);

  await page.goto(`/movimientos?text=${m}`);
  await expect(page.getByText(`Lunch ${m}`)).toHaveCount(1);
  await expect(page.locator("main")).toContainText("Banker");
});

test("a photo and a recording end in a proposal", async ({ page }) => {
  const m = unique();
  await setUp(page);
  await createAccount(page.request, `Wallet ${m}`, 100_000);
  await page.goto("/banker");
  await page.getByLabel("Fotos").setInputFiles({ name: "receipt.png", mimeType: "image/png", buffer: Buffer.from(await receipt(page), "base64") });
  await expect(page.getByRole("img", { name: "Foto 1" })).toBeVisible();
  await page.getByLabel("Mensaje", { exact: true }).fill(`Corner shop 14500 from Wallet ${m}`);
  await review(page, "banker-photo");
  await page.getByRole("button", { name: "Enviar" }).click();
  await expect(cards(page)).toContainText("14.500");
  await expect(page.locator(".message.user .file")).toContainText(/Foto .*\.jpg/);
  await cards(page).getByRole("button", { name: "Cancelar" }).click();
  await expect(cards(page)).toContainText("Cancelado");

  await page.request.post(`${MODEL()}/heard`, { data: { text: `Bread 8000 from Wallet ${m}` } });
  await page.getByRole("button", { name: "Grabar una nota de voz" }).click();
  await expect(page.getByText(/Grabando 0:0[1-9]/)).toBeVisible();
  await review(page, "banker-recording");
  await page.getByRole("button", { name: "Enviar" }).click();
  await expect(cards(page)).toHaveCount(2);
  await expect(page.getByText(`Bread 8000 from Wallet ${m}`)).toBeVisible();
  await cards(page).last().getByRole("button", { name: "Confirmar" }).click();
  await expect(cards(page).last()).toContainText("Guardado");
  expect(await balance(page, `Wallet ${m}`)).toBe(92_000);

  await page.getByRole("button", { name: "Grabar una nota de voz" }).click();
  await page.getByRole("button", { name: "Descartar" }).click();
  await expect(cards(page)).toHaveCount(2);
});

test("a photo explained with a recording stays with the transaction", async ({ page }) => {
  const m = unique();
  await setUp(page);
  await createAccount(page.request, `Wallet ${m}`, 100_000);
  await page.request.post(`${MODEL()}/heard`, { data: { text: `Corner shop ${m} 14500 from Wallet ${m}` } });
  await page.goto("/banker");
  await page.getByLabel("Fotos").setInputFiles({ name: "receipt.png", mimeType: "image/png", buffer: Buffer.from(await receipt(page), "base64") });
  await expect(page.getByRole("img", { name: "Foto 1" })).toBeVisible();
  // Both are there: the photo can go alone or with a recording.
  await expect(page.getByRole("button", { name: "Enviar" })).toBeEnabled();
  await page.getByRole("button", { name: "Grabar una nota de voz" }).click();
  await expect(page.getByText(/Grabando 0:0[1-9], con 1 foto/)).toBeVisible();
  await page.getByRole("button", { name: "Enviar" }).click();
  await expect(cards(page)).toContainText(/14\.500.*Adjuntos.*Foto/s);
  await expect(page.locator(".message.user")).toContainText(/Foto .*\.jpg.*Nota de voz.*Corner shop/s);
  await expect(page.getByRole("img", { name: "Foto 1" })).toHaveCount(0);
  await review(page, "banker-photo-and-voice");

  // It can be taken away before confirming, or another one added.
  await cards(page).getByRole("button", { name: "Editar" }).click();
  const sheet = page.getByRole("dialog", { name: "Revisar propuesta" });
  await sheet.getByLabel("Archivos").setInputFiles({ name: "warranty.pdf", mimeType: "application/pdf", buffer: Buffer.from("%PDF-1.4 made up") });
  await expect(sheet.locator(".file")).toHaveCount(2);
  await sheet.getByRole("button", { name: "Confirmar gasto" }).click();
  await expect(cards(page)).toContainText("Guardado");
  await page.goto(`/movimientos?text=${m}`);
  await expect(page.locator("main")).toContainText("2 adjuntos");
});

test("several conversations, seen from any device", async ({ page }) => {
  const m = unique();
  await setUp(page);
  const send = (conversation: string, text: string) =>
    page.request.post(`/api/conversations/${conversation}/messages`, { multipart: { id: newId(), text } });
  const [one, two] = [newId(), newId()];
  await send(one, `First ${m}`);
  await send(two, `Second ${m}`);
  await page.goto("/banker");
  await page.getByRole("link", { name: new RegExp(`First ${m}`) }).click();
  await expect(page.getByText(`Dijiste: First ${m}`)).toBeVisible();
  await expect(page.getByText(`Dijiste: Second ${m}`)).toHaveCount(0);

  // Something said from the phone shows up here by itself.
  await send(one, `From the phone ${m}`);
  await expect(page.getByText(`Dijiste: From the phone ${m}`)).toBeVisible({ timeout: 12_000 });
  await review(page, "banker-conversation");

  await say(page, `fail ${m}`);
  await expect(page.getByText("El proveedor del Banker no respondió.")).toBeVisible();
  await page.getByRole("button", { name: "Reintentar" }).click();
  await expect(page.getByText(`Dijiste: fail ${m}`)).toBeVisible();

  await page.getByRole("button", { name: "Eliminar" }).click();
  await page.getByRole("dialog").getByRole("button", { name: "Eliminar conversación" }).click();
  await expect(page).toHaveURL(/\/banker$/);
  await expect(page.getByRole("link", { name: new RegExp(`Second ${m}`) })).toBeVisible();
  await expect(page.getByRole("link", { name: new RegExp(`First ${m}`) })).toHaveCount(0);
  await review(page, "banker-new");
});

test("the Discord bot is set up from the settings", async ({ page }) => {
  await setUp(page);
  await page.goto("/asistente");
  const discord = page.getByRole("region", { name: "Discord" });
  await discord.getByLabel("Token del bot").fill("another");
  await discord.getByRole("button", { name: "Guardar el bot" }).click();
  await expect(discord.getByRole("alert")).toHaveText("Discord no aceptó ese token. Cópialo de nuevo.");
  await discord.getByLabel("Token del bot").fill("made-up-token");
  await discord.getByRole("button", { name: "Guardar el bot" }).click();
  await expect(discord.getByRole("status")).toContainText("Banker de prueba se está conectando. Falta que te reconozca.");
  await expect(discord.locator(".link-code")).toHaveText(/^[0-9a-f]{10}$/);
  await expect(discord.getByRole("link", { name: /Agrega el bot/ })).toHaveAttribute("href", /client_id=900/);
  await discord.scrollIntoViewIfNeeded();
  await review(page, "banker-discord");

  // Someone wrote the code: it is seen without reloading.
  await page.route("**/api/discord", async (route) => {
    if (route.request().method() !== "GET") return route.fallback();
    const r = await route.fetch();
    await route.fulfill({ response: r, json: { ...(await r.json()), connected: true, linked: "Alex", code: null } });
  });
  await expect(discord.getByRole("status")).toContainText("está conectado. Te responde a ti, Alex.", { timeout: 8_000 });
  await discord.scrollIntoViewIfNeeded();
  await review(page, "banker-discord-linked");
  await page.unroute("**/api/discord");
  await discord.getByRole("button", { name: "Quitar Discord" }).click();
  await page.getByRole("dialog").getByRole("button", { name: "Quitar el bot" }).click();
  await expect(discord.getByLabel("Token del bot")).toBeVisible();
});

test("the Telegram bot is found with its link", async ({ page }) => {
  await setUp(page);
  await page.goto("/asistente");
  const telegram = page.getByRole("region", { name: "Telegram" });
  await telegram.getByLabel("Token del bot").fill("901:other");
  await telegram.getByRole("button", { name: "Guardar el bot" }).click();
  await expect(telegram.getByRole("alert")).toHaveText("Telegram no aceptó ese token. Cópialo de nuevo.");
  await telegram.getByLabel("Token del bot").fill("900:made-up");
  await telegram.getByRole("button", { name: "Guardar el bot" }).click();
  await expect(telegram.getByRole("status")).toContainText("Falta que te reconozca.");
  const code = await telegram.locator(".link-code").textContent();
  await expect(telegram.getByRole("link", { name: "Abrir el bot en Telegram" })).toHaveAttribute("href", `https://t.me/made_up_bot?start=${code}`);
  await telegram.scrollIntoViewIfNeeded();
  await review(page, "banker-telegram");
  await telegram.getByRole("button", { name: "Quitar Telegram" }).click();
  await page.getByRole("button", { name: "Quitar el bot" }).click();
  await expect(telegram.getByLabel("Token del bot")).toBeVisible();
});

test("everyone links their own Discord, and only the administrator changes the bot", async ({ page, browser, playwright, baseURL }) => {
  await setUp(page);
  const person = await addPerson(page.request, playwright, baseURL!);
  const context = await browser.newContext({ baseURL: baseURL!, storageState: { cookies: (await person.api.storageState()).cookies, origins: [] } });
  const theirs = await context.newPage();
  // Their assistant is another one: it starts without a key, and without what the administrator accepted.
  await theirs.goto("/asistente");
  await expect(theirs.getByText("Funciona con tu propia clave")).toBeVisible();
  await expect(theirs.getByLabel(/^Acepto que lo que le escriba/)).not.toBeChecked();
  await expect(theirs.getByRole("region", { name: "Discord" })).toHaveCount(0);
  await put(person.api, "/assistant", {
    provider: "compatible", url: MODEL(), model: "made-up", key: "another-made-up-key", reads_images: true,
    price: { input: 100_000, cached: 10_000, output: 500_000 }, voice: null, monthly_limit: 1_000_000, keep_days: null, accepted: true,
  });
  await theirs.reload();
  const discord = theirs.getByRole("region", { name: "Discord" });
  await expect(discord.getByText("Todavía no hay un bot.")).toBeVisible();
  await expect(discord.getByLabel("Token del bot")).toHaveCount(0);

  const { code } = await put<{ code: string }>(page.request, "/discord", { token: "made-up-token" });
  await theirs.reload();
  await discord.getByRole("button", { name: "Vincular mi cuenta" }).click();
  await expect(discord.locator(".link-code")).toHaveText(/^[0-9a-f]{10}$/);
  await expect(discord.locator(".link-code")).not.toHaveText(code);
  for (const name of ["Cambiar el token", "Quitar Discord"]) await expect(discord.getByRole("button", { name })).toHaveCount(0);
  await review(theirs, "banker-discord-person");
  expect((await page.request.delete("/api/discord")).ok()).toBe(true);
  await context.close();
  await person.api.dispose();
});

test("stops at the limit until the user goes on, and the rest does not depend on it", async ({ page }) => {
  const m = unique();
  await setUp(page, { monthly_limit: 0 });
  await page.goto("/banker");
  await expect(page.getByText("Llegaste al tope del mes:")).toBeVisible();
  await review(page, "banker-limit");
  await page.getByRole("button", { name: "Seguir usándolo este mes" }).click();
  await say(page, `Hello ${m}`);
  await expect(page.getByText(`Dijiste: Hello ${m}`)).toBeVisible();
  await setUp(page);

  await page.route("**/api/assistant", (r) => r.fulfill({ status: 500, json: { code: "internal" } }));
  await page.goto("/");
  const account = await createAccount(page.request, `Alone ${m}`, 10_000);
  await createExpense(page.request, account, 1_000, `Alone ${m}`, { date: today() });
  await page.goto(`/movimientos?text=${m}`);
  await expect(page.locator("main").getByRole("button", { name: new RegExp(`Alone ${m}`) })).toBeVisible();
});

test("a failed voice note can be sent again without recording twice", async ({ page }) => {
  const m = unique();
  await setUp(page);
  await createAccount(page.request, `Wallet ${m}`, 100_000);
  await page.goto("/banker");
  await page.request.post(`${MODEL()}/heard`, { data: { text: `Bread 8000 from Wallet ${m}` } });
  await page.getByRole("button", { name: "Grabar una nota de voz" }).click();
  await expect(page.getByText(/Grabando 0:0[1-9]/)).toBeVisible();
  await page.route("**/api/conversations/*/messages", (route) => route.fulfill({ status: 503, json: { code: "internal" } }), { times: 1 });
  await page.getByRole("button", { name: "Enviar" }).click();
  await page.getByRole("button", { name: "Reintentar" }).click();
  await expect(page.getByRole("log", { name: "Mensajes" }).getByText(`Bread 8000 from Wallet ${m}`)).toBeVisible();
  await expect(cards(page)).toHaveCount(1);
});
