import type { LoginInput } from "../../../api/types/session/LoginInput";
import type { SetupInput } from "../../../api/types/session/SetupInput";
import type { UserInput } from "../../../api/types/session/UserInput";
import type { PasswordInput } from "../../../api/types/session/PasswordInput";
import type { Person } from "../../../api/types/session/Person";
import type { Invitation } from "../../../api/types/session/Invitation";
import type { UserStatus } from "../../../api/types/session/UserStatus";
import type { Device } from "../../../api/types/session/Device";
import type { SessionStatus } from "../../../api/types/session/SessionStatus";
import type { User } from "../../../api/types/session/User";
import { read, request } from "../../../infrastructure/http/client.ts";

export const readSession = () => read<SessionStatus>("/session");
/** The phones and browsers where this user is in. */
export const listDevices = () => request<Device[]>("GET", "/sessions");
/** Only for the administrator. */
export const listUsers = () => request<User[]>("GET", "/users");

export const signIn = (d: LoginInput) => request<SessionStatus>("POST", "/session", d);
export const setUp = (d: SetupInput) => request<SessionStatus>("POST", "/setup", d);
export const signOut = () => request<SessionStatus>("DELETE", "/session");
export const changePerson = (d: UserInput) => request<Person>("PUT", "/me", d);
export const changePassword = (d: PasswordInput) => request<Device[]>("PUT", "/me/password", d);
export const closeDevice = (d: Device) => request<Device[]>("DELETE", `/sessions/${d.id}`);
export const inviteUser = (d: UserInput) => request<Invitation>("POST", "/users", d);
export const renewCode = (id: string) => request<Invitation>("POST", `/users/${id}/code`);
export const changeUser = (id: string, d: UserStatus) => request<User[]>("PUT", `/users/${id}`, d);
