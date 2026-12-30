import { defineConfig, type PlaywrightTestOptions } from "@playwright/test";
import { THEMES } from "../src/features/appearance/model/themes.ts";

/**
 * Each size runs in its own process, with its own server and database, to go in parallel without mixing.
 * Uses the compiled server and `dist`: run `cargo build --release` and `pnpm build` first.
 * The service worker is only let in where it is tested: it would hide requests from `page.route`.
 * With KEEL_E2E_LOOK=pastel, `appearance.spec.ts` goes through every screen in that theme, in its own process too.
 * With KEEL_E2E_SHARD=1/2 and 2/2, each half also runs in its own process.
 */
export function configure(name: string, port: number, device: Partial<PlaywrightTestOptions>) {
  const [shard, shards] = (process.env.KEEL_E2E_SHARD ?? "1/1").split("/").map(Number) as [number, number];
  const look = process.env.KEEL_E2E_LOOK ?? THEMES[0].id;
  port += (shard - 1) * 10 + THEMES.findIndex((t) => t.id === look) * 100;
  const run = `${name}-${look}-${shard}`;
  const output = `../test-results/${run}`;
  const session = `test-results/${run}-session.json`;
  return defineConfig({
    testDir: ".",
    // Those of the edition without a server have their own.
    testIgnore: /e2e\/local\//,
    outputDir: output,
    globalSetup: "./server.ts",
    workers: 1,
    // Splits by test and not by file; with a single worker the order is kept.
    fullyParallel: true,
    shard: { current: shard, total: shards },
    metadata: { port, session, look },
    use: { ...device, baseURL: `http://127.0.0.1:${port}`, locale: "es-CO", timezoneId: "America/Bogota", serviceWorkers: "block",
      // A microphone that beeps.
      permissions: ["microphone"], launchOptions: { args: ["--use-fake-device-for-media-stream", "--use-fake-ui-for-media-stream"] },
      trace: "retain-on-failure" },
    projects: [
      { name: "login", testMatch: /login\.setup\.ts/ },
      { name, dependencies: ["login"], testMatch: /.*\.spec\.ts/, use: { storageState: session } },
    ],
  });
}
