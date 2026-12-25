import { QueryClientProvider } from "@tanstack/react-query";
import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { queryClient } from "./api/queries.ts";
import { App } from "./App.tsx";
import { resume } from "./offline/session.ts";
import { startSync } from "./offline/sync.ts";
import { startWorker } from "./offline/worker.ts";
import { readEffects } from "./shared/store.ts";
import { Toasts } from "./shared/ui/blocks/Toasts.tsx";
import "./styles.css";

const root = document.documentElement;
// Some themes greet, once: what arrives later no longer moves.
if (readEffects() === "on") {
  root.dataset.opening = "";
  setTimeout(() => delete root.dataset.opening, 1500);
}
await resume(queryClient);
startSync();
createRoot(document.getElementById("root")!).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}>
      <App />
      <Toasts />
    </QueryClientProvider>
  </StrictMode>,
);
void startWorker();
