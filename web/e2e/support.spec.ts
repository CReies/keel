import AxeBuilder from "@axe-core/playwright";
import { expect, test } from "@playwright/test";
import { THEMES } from "../src/features/appearance/model/themes.ts";

test("the settings have a button to support Keel that reads well in every theme", async ({ page }, info) => {
  await page.goto("/ajustes");
  const button = page.getByRole("link", { name: "Apoyar Keel" });
  await expect(button).toHaveAttribute("href", "https://github.com/sponsors/CReies");
  await expect(button).toHaveAttribute("target", "_blank");
  await button.scrollIntoViewIfNeeded();
  await page.screenshot({ path: `screenshots/${info.project.name}-support.png` });
  for (const mode of ["light", "dark"] as const) {
    await page.emulateMedia({ colorScheme: mode });
    for (const { id } of THEMES) {
      await page.evaluate((look) => (document.documentElement.dataset.look = look), id);
      const r = await new AxeBuilder({ page }).include(".button.support").withRules(["color-contrast"]).analyze();
      expect(r.violations, `${id} ${mode}`).toEqual([]);
      await button.screenshot({ path: `screenshots/support-${info.project.name}-${id}-${mode}.png` });
    }
  }
});
