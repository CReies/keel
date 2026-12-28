import type { OfferedPlugin } from "../../../api/types/OfferedPlugin";
import type { Plugin } from "../../../api/types/Plugin";
import type { PluginPreview } from "../../../api/types/PluginPreview";
import type { Plugins } from "../../../api/types/Plugins";
import { request } from "../../../infrastructure/http/client.ts";

export const listPlugins = () => request<Plugins>("GET", "/plugins");
export const listOffers = () => request<OfferedPlugin[]>("GET", "/plugins/official");
export const installOffer = (id: string) => request<Plugin>("POST", `/plugins/official/${encodeURIComponent(id)}`);
export const previewFile = (file: File) => request<PluginPreview>("POST", "/plugins/file/preview", file);
export const installFile = (file: File) => request<Plugin>("POST", "/plugins/file", file);
export const removePlugin = (id: string) => request("DELETE", `/plugins/installed/${encodeURIComponent(id)}`);
