import type { LoginInput } from "../../../api/types/LoginInput";
import type { SetupInput } from "../../../api/types/SetupInput";
import type { UserInput } from "../../../api/types/UserInput";
import type { PasswordInput } from "../../../api/types/PasswordInput";
import type { Person } from "../../../api/types/Person";
import type { Invitation } from "../../../api/types/Invitation";
import type { UserStatus } from "../../../api/types/UserStatus";
import type { Device } from "../../../api/types/Device";
import type { SessionStatus } from "../../../api/types/SessionStatus";
import type { User } from "../../../api/types/User";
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
