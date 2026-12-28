import { request } from "../../../infrastructure/http/client.ts";
import { formOf, type Attached } from "../model/banker.ts";
import type { AssistantInput } from "../../../api/types/AssistantInput";
import type { AssistantStatus } from "../../../api/types/AssistantStatus";
import type { DiscordInput } from "../../../api/types/DiscordInput";
import type { DiscordStatus } from "../../../api/types/DiscordStatus";
import type { LocalServices } from "../../../api/types/LocalServices";
import type { Transaction } from "../../../api/types/Transaction";
import type { Conversation } from "../../../api/types/Conversation";
import type { ConversationSummary } from "../../../api/types/ConversationSummary";

export const getAssistant = () => request<AssistantStatus>("GET", "/assistant");
export const getLocalServices = () => request<LocalServices>("GET", "/assistant/services");
export const saveLocalServices = (d: LocalServices) => request<LocalServices>("PUT", "/assistant/services", d);
export const listConversations = () => request<ConversationSummary[]>("GET", "/conversations");
export const readConversation = (id: string) => request<Conversation>("GET", `/conversations/${id}`);
export const sendMessage = (conversation: string, id: string, text: string, files: Attached) =>
  request<Conversation>("POST", `/conversations/${conversation}/messages`, formOf(id, text, files));
export const getDiscord = () => request<DiscordStatus>("GET", "/discord");
export const unlockAssistant = () => request<AssistantStatus>("POST", "/assistant/unlock");
export const deleteConversation = (id: string) => request<null>("DELETE", `/conversations/${id}`);
export const createCode = () => request<DiscordStatus>("POST", "/discord/code");
export const removeDiscord = () => request<DiscordStatus>("DELETE", "/discord");
export const unlinkDiscord = () => request<DiscordStatus>("DELETE", "/discord/link");
export const saveDiscord = (d: DiscordInput) => request<DiscordStatus>("PUT", "/discord", d);
export const saveAssistant = (d: AssistantInput) => request<AssistantStatus>("PUT", "/assistant", d);
export const undoProposal = (id: string) => request<null>("POST", `/proposals/${id}/undo`);
export const confirmProposal = (id: string) => request<Transaction>("POST", `/proposals/${id}/confirm`);
export const cancelProposal = (id: string) => request<null>("POST", `/proposals/${id}/cancel`);
