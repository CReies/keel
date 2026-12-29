import type { UserStatus } from "../../../api/types/session/UserStatus";
import { useWrite } from "../../../infrastructure/query/write.ts";
import { useQuery } from "@tanstack/react-query";
import { listUsers, inviteUser, renewCode, changeUser } from "../services/session.ts";

export const useUsers = (enabled = true) => useQuery({ queryKey: ["users"], queryFn: listUsers, enabled });

export const useInviteUser = () => useWrite(inviteUser);
export const useRenewCode = (id: string) => useWrite(() => renewCode(id));
export const useChangeUser = (id: string) => useWrite((data: UserStatus) => changeUser(id, data));
