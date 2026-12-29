import { useQuery } from "@tanstack/react-query";
import type { BotInput } from "../../../api/types/banker/BotInput";
import { useWrite } from "../../../infrastructure/query/write.ts";
import * as api from "../services/banker.ts";
import type { Service } from "../model/bots.ts";

export const useBot = (s: Service) =>
  useQuery({
    queryKey: [s],
    queryFn: () => api.getBot(s),
    // What happens in the chat is seen here without reloading.
    refetchInterval: (x) => (x.state.data && x.state.data.token !== "missing" ? 4000 : false),
  });
export const useCreateCode = (s: Service) => useWrite(() => api.createCode(s));
export const useRemoveBot = (s: Service) => useWrite(() => api.removeBot(s));
export const useUnlinkBot = (s: Service) => useWrite(() => api.unlinkBot(s));
export const useSaveBot = (s: Service) => useWrite((d: BotInput) => api.saveBot(s, d));
