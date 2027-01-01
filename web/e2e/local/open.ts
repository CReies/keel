import type { Browser, BrowserContextOptions } from "@playwright/test";

const OPTIONS: BrowserContextOptions = { baseURL: "http://127.0.0.1:4790", locale: "es-CO", timezoneId: "America/Bogota", serviceWorkers: "block" };

/** The browser of a person. WebKit has no files of its own in the private mode that the tests use: it needs a profile, in a new folder. */
export async function open(browser: Browser) {
  const type = browser.browserType();
  const context = await (type.name() === "webkit" ? type.launchPersistentContext("", OPTIONS) : browser.newContext(OPTIONS));
  context.on("console", (m) => m.text().startsWith("Keel") && console.log(m.text()));
  return context;
}
