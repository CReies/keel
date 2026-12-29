import type { KeyState } from "../../../api/types/KeyState";
import type { OfferedPlugin } from "../../../api/types/OfferedPlugin";
import type { Plugin } from "../../../api/types/Plugin";
import type { PluginPreview } from "../../../api/types/PluginPreview";
import type { Plugins } from "../../../api/types/Plugins";
import { request } from "../../../infrastructure/http/client.ts";

export const listPlugins = () => request<Plugins>("GET", "/plugins");
export const listOffers = () => request<OfferedPlugin[]>("GET", "/plugins/official");
/** The ones that were shown and accepted. Keel refuses it if it asks for another. */
const accepting = (sites: string[]) => (sites.length ? `?sites=${sites.map(encodeURIComponent).join(",")}` : "");

export const installOffer = ({ id, sites }: { id: string; sites: string[] }) => request<Plugin>("POST", `/plugins/official/${encodeURIComponent(id)}${accepting(sites)}`);
export const previewFile = (file: File) => request<PluginPreview>("POST", "/plugins/file/preview", file);
export const installFile = ({ file, sites }: { file: File; sites: string[] }) => request<Plugin>("POST", `/plugins/file${accepting(sites)}`, file);
export const savePluginKey = (id: string, key: string) => request<KeyState>("PUT", `/plugins/installed/${encodeURIComponent(id)}/key`, { key });
export const removePlugin = (id: string) => request("DELETE", `/plugins/installed/${encodeURIComponent(id)}`);
