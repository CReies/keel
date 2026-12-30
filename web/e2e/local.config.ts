import { defineConfig, devices } from "@playwright/test";

/** The Keel without a server. It needs `pnpm build:local` first, with what `crates/browser` builds in `wasm`. */
export default defineConfig({
  testDir: "./local",
  outputDir: "../test-results/local",
  globalSetup: "./local/serve.ts",
  workers: 2,
  fullyParallel: true,
  use: { ...devices["Desktop Chrome"], baseURL: "http://127.0.0.1:4790", locale: "es-CO", timezoneId: "America/Bogota", serviceWorkers: "block", trace: "retain-on-failure" },
});
