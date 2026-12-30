import { readFileSync } from "node:fs";
import { join } from "node:path";
import { defineConfig } from "vite";

/** The PDF reader for the Android app, which carries it among its files, and the notices. */
export default defineConfig({
  root: "phone",
  base: "/",
  publicDir: false,
  define: { __LOCAL__: "false" },
  plugins: [
    {
      name: "notices",
      // The app carries the same notices as the web, and shows them without a network.
      generateBundle() {
        this.emitFile({ type: "asset", fileName: "licencias.txt", source: readFileSync(join(import.meta.dirname, "public/licencias.txt"), "utf8") });
      },
    },
  ],
  build: { outDir: "../../android/app/src/main/assets/pdf", emptyOutDir: true, assetsInlineLimit: 0, modulePreload: { polyfill: false } },
});
