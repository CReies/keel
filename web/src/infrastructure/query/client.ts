import { QueryCache, QueryClient } from "@tanstack/react-query";
import { ApiError } from "../../shared/lib/errors.ts";

const isLogicError = (e: unknown) => e instanceof ApiError && !["offline", "internal"].includes(e.code);

export const queryClient = new QueryClient({
  queryCache: new QueryCache({
    onError(e) {
      // The session expired, or it is of someone else now: it is queried again and the page starts over.
      if (e instanceof ApiError && ["no_session", "other_user"].includes(e.code)) {
        void queryClient.invalidateQueries({ queryKey: ["session"] });
      }
    },
  }),
  defaultOptions: {
    // The browser may believe there is no network and still reach the server: Keel finds out by asking.
    queries: { staleTime: 30_000, networkMode: "always", retry: (n, e) => !isLogicError(e) && n < 1 },
    mutations: { networkMode: "always" },
  },
});
