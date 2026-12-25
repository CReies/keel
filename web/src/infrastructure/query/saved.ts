import { load } from "../storage/saved.ts";

/** Kept on this device to see it without a connection. Its key is also where it is kept: changing one loses the other. */
export const saved = <T>(queryKey: unknown[], ask: string | (() => Promise<T>)) => ({ queryKey, queryFn: () => load<T>(queryKey, ask) });
