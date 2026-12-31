import { expect, type Page, test } from "@playwright/test";
import { Google } from "./google.ts";
import { addAccount, begin, device, go, join } from "./people.ts";

/** Leaves the only expense that there is with another amount. */
async function correct(page: Page, amount: string) {
  await go(page, "/movimientos");
  await page.locator("main").getByText("Market").click();
  const sheet = page.getByRole("dialog", { name: "Editar gasto" });
  await sheet.getByLabel(/^Monto en/).fill(amount);
  await sheet.getByRole("button", { name: "Guardar gasto" }).click();
  await expect(sheet).toBeHidden();
}

async function sync(page: Page) {
  await go(page, "/datos");
  await page.getByRole("button", { name: "Sincronizar ahora" }).click();
  await expect(page.getByText("Guardado en Drive")).toBeVisible();
}

const clash = (page: Page) => page.getByRole("article", { name: "Cambio que chocó" });

for (const [choice, amount] of [["Aplicar el cambio", "9.000"], ["Dejarlo como está", "8.000"]] as const) {
  test(`what clashed is chosen once and stays the same on both: ${choice}`, async ({ browser }) => {
    const google = new Google();
    const [phone, laptop] = [await device(browser, google), await device(browser, google)];
    await addAccount(phone, "River Bank");
    await go(phone, "/movimientos");
    await phone.getByRole("button", { name: /^Registrar/ }).first().click();
    const sheet = phone.getByRole("dialog", { name: "Registrar" });
    await sheet.getByLabel(/^Monto en/).fill("7000");
    await sheet.getByLabel("Descripción").fill("Market");
    await sheet.getByRole("button", { name: "Guardar gasto" }).click();
    await expect(sheet).toBeHidden();
    await begin(phone);
    await join(laptop);

    // Neither of them knows what the other one does.
    google.answers = 503;
    await correct(phone, "8000");
    await correct(laptop, "9000");
    google.answers = undefined;
    await sync(phone);
    await sync(laptop);
    await expect(clash(laptop)).toContainText("9.000");
    await expect(clash(laptop)).toContainText("8.000");
    await sync(phone);
    await expect(clash(phone)).toHaveCount(1);

    await clash(phone).getByRole("button", { name: choice }).click();
    await expect(clash(phone)).toHaveCount(0);
    await sync(phone);
    await sync(laptop);
    await expect(clash(laptop)).toHaveCount(0);
    for (const page of [phone, laptop]) {
      await go(page, "/movimientos");
      await expect(page.locator("main")).toContainText(amount);
    }
  });
}
