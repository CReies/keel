import type { Plugin } from "vite";

/** The page waits for its language, but not the network: both are asked for at once. */
export const preloadPage = (): Plugin => ({
  name: "keel-preload",
  transformIndexHtml: {
    order: "post",
    handler(_, { bundle }) {
      const chunks = Object.values(bundle ?? {}).filter((c) => c.type === "chunk");
      const page = chunks.find((c) => c.facadeModuleId?.endsWith("/app/bootstrap.tsx"));
      const entry = chunks.find((c) => c.isEntry);
      const files = page ? [page.fileName, ...page.imports].filter((f) => f !== entry?.fileName && !entry?.imports.includes(f)) : [];
      return files.map((f) => ({ tag: "link", attrs: { rel: "modulepreload", crossorigin: true, href: `/${f}` }, injectTo: "head" as const }));
    },
  },
});
