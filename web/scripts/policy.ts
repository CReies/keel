import type { Plugin } from "vite";

/** Without a server that sends it, the policy goes in the page. WebAssembly is Keel itself. */
const POLICY = "default-src 'self'; script-src 'self' 'wasm-unsafe-eval'; img-src 'self' data:; style-src 'self'; object-src 'none'; base-uri 'none'; form-action 'self'";

export const policy = (): Plugin => ({
  name: "keel-policy",
  transformIndexHtml: () => [{ tag: "meta", attrs: { "http-equiv": "Content-Security-Policy", content: POLICY }, injectTo: "head-prepend" }],
});
