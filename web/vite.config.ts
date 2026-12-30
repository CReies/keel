import { readFileSync } from "node:fs";
import { join } from "node:path";
import react from "@vitejs/plugin-react";
import { VitePWA } from "vite-plugin-pwa";
import { defineConfig } from "vitest/config";
import { policy } from "./scripts/policy.ts";
import { languages } from "./scripts/languages.ts";
import { preloadPage } from "./scripts/preload.ts";

const version = /^version = "(.*)"$/m.exec(readFileSync(join(import.meta.dirname, "../Cargo.toml"), "utf8"))![1];

/** With `--mode browser`, the Keel that works without a server. It takes from `wasm` what `crates/browser` builds. */
export default defineConfig(({ mode }) => {
  const isLocal = mode === "browser";
  return {
  plugins: [
    react(),
    languages(),
    preloadPage(),
    ...(isLocal ? [policy()] : []),
    VitePWA({
      // The manifest is in `public` and the page registers the worker: here only the list of files is made.
      manifest: false,
      injectRegister: false,
      registerType: "prompt",
      workbox: {
        globPatterns: ["**/*.{html,js,mjs,css,woff2,svg,png,webmanifest,wasm}"],
        // Each person only needs theirs: it is kept the first time it is read.
        globIgnores: ["**/language-*.js"],
        runtimeCaching: [{ urlPattern: /\/assets\/language-.*\.js$/, handler: "CacheFirst", options: { cacheName: "languages", expiration: { maxEntries: 4 } } }],
        maximumFileSizeToCacheInBytes: isLocal ? 8_000_000 : 4_000_000,
        dontCacheBustURLsMatching: /^assets\//,
        navigateFallback: "/index.html",
        // What the API answers is private: the worker never touches it.
        navigateFallbackDenylist: [/^\/api\//, /^\/licencias\.txt$/],
        cleanupOutdatedCaches: true,
      },
    }),
  ],
  // Inside the styles, the policy of the page would not let the small font in.
  resolve: {
    alias: {
      "keel-browser": join(import.meta.dirname, "wasm/keel_browser.js"),
    },
  },
  worker: { format: "es" as const },
  build: {
    outDir: isLocal ? "dist-local" : "dist",
    assetsInlineLimit: 0,
    rollupOptions: { output: { chunkFileNames: (c) => (c.facadeModuleId?.includes("virtual:language/") ? "assets/language-[hash].js" : "assets/[name]-[hash].js") } },
  },
  define: { __BUILD__: JSON.stringify(String(Date.now())), __LOCAL__: JSON.stringify(isLocal), __VERSION__: JSON.stringify(version) },
  server: { proxy: { "/api": "http://127.0.0.1:8080" } },
  test: { include: ["src/**/*.test.ts"] },
};
});
