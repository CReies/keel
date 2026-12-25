import { useQuery } from "@tanstack/react-query";
import { listUsers } from "../services/session.ts";

export const useUsers = (enabled = true) => useQuery({ queryKey: ["users"], queryFn: listUsers, enabled });
