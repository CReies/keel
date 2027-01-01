import { readFile } from "node:fs/promises";
import { expect, test } from "@playwright/test";
import { Google } from "./google.ts";
import { addAccount, begin, device, go, join } from "./people.ts";

test("everything is deleted from Drive, and each device keeps what it has", async ({ browser }) => {
  const google = new Google();
  const [phone, laptop] = [await device(browser, google), await device(browser, google)];
  await addAccount(phone, "River Bank");
  await begin(phone);
  await join(laptop);

  await laptop.getByText("Copias y opciones de Drive").click();
  await laptop.getByRole("button", { name: "Ver las copias" }).click();
  const download = laptop.waitForEvent("download");
  await laptop.getByRole("button", { name: "Descargar", exact: true }).first().click();
  // It comes out open: any Keel can restore it.
  expect((await readFile(await (await download).path())).subarray(0, 15).toString()).toBe("SQLite format 3");

  await laptop.getByRole("button", { name: "Borrar todo de Google Drive" }).click();
  await laptop.getByRole("button", { name: "Sí, borrar todo" }).click();
  await expect(laptop.getByRole("button", { name: "Conectar Google Drive" })).toBeVisible();
  expect(google.files).toEqual([]);

  await phone.getByRole("button", { name: "Sincronizar ahora" }).click();
  await expect(phone.getByText("se borraron desde otro dispositivo")).toBeVisible();
  expect(google.files).toEqual([]);
  await phone.getByRole("button", { name: "Seguir sin sincronizar" }).click();
  await expect(phone.getByRole("button", { name: "Conectar Google Drive" })).toBeVisible();
  for (const page of [phone, laptop]) {
    await go(page, "/cuentas");
    await expect(page.locator("main")).toContainText("River Bank");
  }
});

test("without the phrase nor the code, the only thing left is to begin again", async ({ browser }) => {
  const google = new Google();
  const [phone, laptop] = [await device(browser, google), await device(browser, google)];
  await addAccount(phone, "River Bank");
  await begin(phone);
  await addAccount(laptop, "Old Bank");
  await laptop.goto("/datos");
  await laptop.getByRole("button", { name: "Conectar Google Drive" }).click();
  await laptop.getByRole("button", { name: "Olvidé la frase" }).click();
  await laptop.getByText("Tampoco tengo el código").click();
  await laptop.getByRole("button", { name: "Sí, borrar todo" }).click();
  await expect(laptop.getByText("Keel ya no tiene nada")).toBeVisible();
  expect(google.files).toEqual([]);
  await begin(laptop);
  await go(laptop, "/cuentas");
  await expect(laptop.locator("main")).toContainText("Old Bank");
});
