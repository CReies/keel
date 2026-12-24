import { QueryClientProvider } from "@tanstack/react-query";
import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { queryClient } from "./api/queries.ts";
import { App } from "./App.tsx";
import { hydrate } from "./offline/saved.ts";
import { startSync } from "./offline/sync.ts";
import { startWorker } from "./offline/worker.ts";
import { Toasts } from "./shared/toasts.tsx";
import "./styles.css";

startSync();
await hydrate(queryClient);
createRoot(document.getElementById("root")!).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}>
      <App />
      <Toasts />
    </QueryClientProvider>
  </StrictMode>,
);
void startWorker();
