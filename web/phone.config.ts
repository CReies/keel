import { defineConfig } from "vite";

/** The PDF reader for the Android app, which carries it among its files. */
export default defineConfig({
  root: "phone",
  base: "/",
  publicDir: false,
  build: { outDir: "../../android/app/src/main/assets/pdf", emptyOutDir: true, assetsInlineLimit: 0, modulePreload: { polyfill: false } },
});
