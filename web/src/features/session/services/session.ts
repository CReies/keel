import type { Device } from "../../../api/types/Device";
import type { SessionStatus } from "../../../api/types/SessionStatus";
import type { User } from "../../../api/types/User";
import { read, request } from "../../../infrastructure/http/client.ts";

export const readSession = () => read<SessionStatus>("/session");
/** The phones and browsers where this user is in. */
export const listDevices = () => request<Device[]>("GET", "/sessions");
/** Only for the administrator. */
export const listUsers = () => request<User[]>("GET", "/users");
