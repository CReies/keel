import type { FullConfig } from "@playwright/test";
import { spawn } from "node:child_process";
import { mkdtempSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { startModel } from "./model.ts";
import { startPlugins } from "./plugins.ts";
import { startPrices } from "./prices.ts";

/** Starts Keel with an empty database in a temporary folder and reads the first-use code. */
export default async function (config: FullConfig) {
  const data = mkdtempSync(join(tmpdir(), "keel-e2e-"));
  const prices = await startPrices();
  const plugins = await startPlugins();
  process.env.KEEL_PLUGIN_LIST = plugins.url;
  const model = await startModel();
  process.env.KEEL_MODEL = model.url;
  const server = spawn(join("..", "target", "release", "keel"), {
    env: { ...process.env, KEEL_DATA: data, KEEL_WEB: "dist", KEEL_PRICES: prices.url, KEEL_RATES: "off", KEEL_PLUGINS: plugins.url, KEEL_PLUGIN_SITES: plugins.url, KEEL_PROVIDERS: model.url, KEEL_DISCORD: model.url, KEEL_TELEGRAM: model.url, KEEL_PORT: String(config.metadata.port), NO_COLOR: "1" },
  });
  process.env.KEEL_CODE = await new Promise<string>((resolve, reject) => {
    let output = "";
    const read = (t: Buffer) => {
      output += t.toString();
      // What fails inside Keel is not in what it answers.
      for (const line of t.toString().split("\n")) if (line.includes(" ERROR ")) console.error(line);
      const code = /password: ([0-9a-f]+)/.exec(output)?.[1];
      if (code && output.includes("is ready")) resolve(code);
    };
    server.stdout.on("data", read);
    server.stderr.on("data", read);
    server.on("error", reject);
    server.on("exit", () => reject(new Error(`Keel did not start:\n${output}`)));
  });
  return async () => {
    server.removeAllListeners("exit");
    const closed = new Promise((f) => server.once("exit", f));
    server.kill();
    await closed;
    prices.close();
    plugins.close();
    model.close();
    rmSync(data, { recursive: true, force: true });
  };
}
