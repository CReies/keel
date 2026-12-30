import { defineConfig, devices } from "@playwright/test";

/** The tests of the server that also make sense without one, against the Keel of the browser. */
export default defineConfig({
  testDir: ".",
  testMatch: /(budgets|calendar|cards|categories|goals|importing|investments|loans|schedules|balancing|attachments|export)\.spec\.ts/,
  // These pretend that the network fails, read a PDF or look for prices: here nobody does that.
  grepInvert: /@server/,
  outputDir: "../test-results/shared",
  globalSetup: "./local/serve.ts",
  tsconfig: "./local/tsconfig.json",
  workers: 2,
  fullyParallel: true,
  use: { ...devices["Desktop Chrome"], baseURL: "http://127.0.0.1:4790", locale: "es-CO", timezoneId: "America/Bogota", serviceWorkers: "block", trace: "retain-on-failure" },
});
