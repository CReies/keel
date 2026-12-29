import { request } from "../../../infrastructure/http/client.ts";
import { formOf, type Attached } from "../model/banker.ts";
import type { Service } from "../model/bots.ts";
import type { AssistantInput } from "../../../api/types/banker/AssistantInput";
import type { AssistantStatus } from "../../../api/types/banker/AssistantStatus";
import type { BotInput } from "../../../api/types/banker/BotInput";
import type { BotStatus } from "../../../api/types/banker/BotStatus";
import type { LocalServices } from "../../../api/types/banker/LocalServices";
import type { Transaction } from "../../../api/types/transactions/Transaction";
import type { Conversation } from "../../../api/types/banker/Conversation";
import type { ConversationSummary } from "../../../api/types/banker/ConversationSummary";

export const getAssistant = () => request<AssistantStatus>("GET", "/assistant");
export const getLocalServices = () => request<LocalServices>("GET", "/assistant/services");
export const saveLocalServices = (d: LocalServices) => request<LocalServices>("PUT", "/assistant/services", d);
export const listConversations = () => request<ConversationSummary[]>("GET", "/conversations");
export const readConversation = (id: string) => request<Conversation>("GET", `/conversations/${id}`);
export const sendMessage = (conversation: string, id: string, text: string, files: Attached) =>
  request<Conversation>("POST", `/conversations/${conversation}/messages`, formOf(id, text, files));
export const unlockAssistant = () => request<AssistantStatus>("POST", "/assistant/unlock");
export const deleteConversation = (id: string) => request<null>("DELETE", `/conversations/${id}`);
export const saveAssistant = (d: AssistantInput) => request<AssistantStatus>("PUT", "/assistant", d);
export const undoProposal = (id: string) => request<null>("POST", `/proposals/${id}/undo`);
export const confirmProposal = (id: string) => request<Transaction>("POST", `/proposals/${id}/confirm`);
export const cancelProposal = (id: string) => request<null>("POST", `/proposals/${id}/cancel`);

export const getBot = (s: Service) => request<BotStatus>("GET", `/${s}`);
export const saveBot = (s: Service, d: BotInput) => request<BotStatus>("PUT", `/${s}`, d);
export const removeBot = (s: Service) => request<BotStatus>("DELETE", `/${s}`);
export const createCode = (s: Service) => request<BotStatus>("POST", `/${s}/code`);
export const unlinkBot = (s: Service) => request<BotStatus>("DELETE", `/${s}/link`);
