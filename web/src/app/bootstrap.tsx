import { QueryClientProvider } from "@tanstack/react-query";
import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { queryClient } from "../infrastructure/query/client.ts";
import { App } from "./App.tsx";
import { keep } from "./keep.ts";
import { isLookWaiting, openLook, syncLook } from "../features/appearance/facades/look.ts";
import { openRegion } from "../features/region/facades/region.ts";
import { onOpen, resume } from "../infrastructure/storage/session.ts";
import { startSync } from "../infrastructure/offline/sync.ts";
import { startWorker } from "../infrastructure/worker.ts";
import { readEffects } from "../features/appearance/facades/preferences.ts";
import { Toasts } from "../shared/ui/blocks/Toasts.tsx";
import { language } from "../shared/language/current.ts";

const root = document.documentElement;
root.lang = language;
// Some themes greet, once: what arrives later no longer moves.
if (readEffects() === "on") {
  root.dataset.opening = "";
  setTimeout(() => delete root.dataset.opening, 1500);
}
// The day that some themes look at is the one of the region.
onOpen(openRegion);
onOpen(openLook);
/** Not at the top level: what is read later shares its pieces with this file, and then it could not. */
async function open() {
  if (__LOCAL__) (await import("./local.ts")).startLocal();
  await resume(queryClient);
  startSync({ keep, look: { isWaiting: isLookWaiting, sync: syncLook } });
  createRoot(document.getElementById("root")!).render(
    <StrictMode>
      <QueryClientProvider client={queryClient}>
        <App />
        <Toasts />
      </QueryClientProvider>
    </StrictMode>,
  );
  await startWorker();
}
void open();
