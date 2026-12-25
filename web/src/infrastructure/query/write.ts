import { useMutation, useQueryClient } from "@tanstack/react-query";

/** Writes and refreshes everything: a transaction changes balances, summary and lists at once. */
export function useWrite<E, R>(fn: (input: E) => Promise<R>) {
  const c = useQueryClient();
  return useMutation({ mutationFn: fn, onSettled: () => c.invalidateQueries() });
}
