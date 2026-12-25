import { useQuery, useQueryClient } from "@tanstack/react-query";
import { request } from "../infrastructure/http/client.ts";
import type { AssistantStatus } from "../api/types/AssistantStatus";
import type { Conversation } from "../api/types/Conversation";
import type { ConversationSummary } from "../api/types/ConversationSummary";
import { formOf, sentFiles, type Attached } from "./model.ts";

export const useAssistant = () => useQuery({ queryKey: ["assistant"], queryFn: () => request<AssistantStatus>("GET", "/assistant") });

export const useConversations = () =>
  useQuery({ queryKey: ["conversations"], queryFn: () => request<ConversationSummary[]>("GET", "/conversations"), refetchInterval: 20_000 });

export const isAnswering = (c: Conversation | undefined) => c?.messages.some((m) => m.status === "pending") ?? false;

/** Asks often while it is being answered; otherwise, only to see what was sent from another device. */
export const useConversation = (id: string, exists: boolean) =>
  useQuery({
    queryKey: ["conversation", id],
    queryFn: () => request<Conversation>("GET", `/conversations/${id}`),
    enabled: exists,
    staleTime: 0,
    refetchInterval: (q) => (isAnswering(q.state.data) ? 1000 : 8000),
  });

/** Sends a message, or the same one again. Keel answers at once and the reply is read afterwards. */
export function useSend(conversation: string) {
  const c = useQueryClient();
  return async (id: string, text: string, files: Attached) => {
    if (files.photos.length || files.voice) sentFiles.set(id, files);
    const r = await request<Conversation>("POST", `/conversations/${conversation}/messages`, formOf(id, text, files));
    c.setQueryData(["conversation", conversation], r);
    void c.invalidateQueries({ queryKey: ["conversations"] });
  };
}
