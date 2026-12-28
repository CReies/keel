import * as api from "../services/banker.ts";
import { useWrite } from "../../../infrastructure/query/write.ts";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import type { Conversation } from "../../../api/types/Conversation";
import { sentFiles, type Attached } from "../model/banker.ts";

export const useAssistant = () => useQuery({ queryKey: ["assistant"], queryFn: api.getAssistant });

export const useLocalServices = () => useQuery({ queryKey: ["local-services"], queryFn: api.getLocalServices });
export const useSaveLocalServices = () => useWrite(api.saveLocalServices);

export const useConversations = () =>
  useQuery({ queryKey: ["conversations"], queryFn: api.listConversations, refetchInterval: 20_000 });

export const isAnswering = (c: Conversation | undefined) => c?.messages.some((m) => m.status === "pending") ?? false;

/** Asks often while it is being answered; otherwise, only to see what was sent from another device. */
export const useConversation = (id: string, exists: boolean) =>
  useQuery({
    queryKey: ["conversation", id],
    queryFn: () => api.readConversation(id),
    enabled: exists,
    staleTime: 0,
    refetchInterval: (q) => (isAnswering(q.state.data) ? 1000 : 8000),
  });

/** Sends a message, or the same one again. Keel answers at once and the reply is read afterwards. */
export function useSend(conversation: string) {
  const c = useQueryClient();
  return async (id: string, text: string, files: Attached) => {
    if (files.photos.length || files.voice) sentFiles.set(id, files);
    const r = await api.sendMessage(conversation, id, text, files);
    c.setQueryData(["conversation", conversation], r);
    void c.invalidateQueries({ queryKey: ["conversations"] });
  };
}

export const useDiscord = () => useQuery({
    queryKey: ["discord"],
    queryFn: api.getDiscord,
    // What happens in Discord is seen here without reloading.
    refetchInterval: (x) => (x.state.data && x.state.data.token !== "missing" ? 4000 : false),
  });
export const useUnlockAssistant = () => useWrite(api.unlockAssistant);
export const useDeleteConversation = (id: string) => useWrite(() => api.deleteConversation(id));
export const useCreateCode = () => useWrite(api.createCode);
export const useRemoveDiscord = () => useWrite(api.removeDiscord);
export const useUnlinkDiscord = () => useWrite(api.unlinkDiscord);
export const useSaveDiscord = () => useWrite(api.saveDiscord);
export const useSaveAssistant = () => useWrite(api.saveAssistant);
export const useUndoProposal = (id: string) => useWrite(() => api.undoProposal(id));
export const useConfirmProposal = (id: string) => useWrite(() => api.confirmProposal(id));
export const useCancelProposal = (id: string) => useWrite(() => api.cancelProposal(id));
