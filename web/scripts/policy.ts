import type { Plugin } from "vite";

/** Without a server that sends it, the policy goes in the page. WebAssembly is Keel itself. */
const GOOGLE = "https://accounts.google.com/gsi/";
const POLICY = [
  "default-src 'self'",
  // Google does not let its login be kept here.
  `script-src 'self' 'wasm-unsafe-eval' ${GOOGLE}client`,
  "img-src 'self' data:",
  "style-src 'self'",
  `connect-src 'self' ${GOOGLE} https://www.googleapis.com/drive/v3/ https://www.googleapis.com/upload/drive/v3/`,
  `frame-src ${GOOGLE}`,
  "object-src 'none'",
  "base-uri 'none'",
  "form-action 'self'",
].join("; ");

export const policy = (): Plugin => ({
  name: "keel-policy",
  transformIndexHtml: () => [{ tag: "meta", attrs: { "http-equiv": "Content-Security-Policy", content: POLICY }, injectTo: "head-prepend" }],
});
