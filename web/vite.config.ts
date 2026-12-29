import react from "@vitejs/plugin-react";
import { VitePWA } from "vite-plugin-pwa";
import { defineConfig } from "vitest/config";
import { languages } from "./scripts/languages.ts";
import { preloadPage } from "./scripts/preload.ts";

export default defineConfig({
  plugins: [
    react(),
    languages(),
    preloadPage(),
    VitePWA({
      // The manifest is in `public` and the page registers the worker: here only the list of files is made.
      manifest: false,
      injectRegister: false,
      registerType: "prompt",
      workbox: {
        globPatterns: ["**/*.{html,js,mjs,css,woff2,svg,png,webmanifest}"],
        // Each person only needs theirs: it is kept the first time it is read.
        globIgnores: ["**/language-*.js"],
        runtimeCaching: [{ urlPattern: /\/assets\/language-.*\.js$/, handler: "CacheFirst", options: { cacheName: "languages", expiration: { maxEntries: 4 } } }],
        maximumFileSizeToCacheInBytes: 4_000_000,
        dontCacheBustURLsMatching: /^assets\//,
        navigateFallback: "/index.html",
        // What the API answers is private: the worker never touches it.
        navigateFallbackDenylist: [/^\/api\//, /^\/licencias\.txt$/],
        cleanupOutdatedCaches: true,
      },
    }),
  ],
  // Inside the styles, the policy of the page would not let the small font in.
  build: {
    assetsInlineLimit: 0,
    rollupOptions: { output: { chunkFileNames: (c) => (c.facadeModuleId?.includes("virtual:language/") ? "assets/language-[hash].js" : "assets/[name]-[hash].js") } },
  },
  define: { __BUILD__: JSON.stringify(String(Date.now())) },
  server: { proxy: { "/api": "http://127.0.0.1:8080" } },
  test: { include: ["src/**/*.test.ts"] },
});
