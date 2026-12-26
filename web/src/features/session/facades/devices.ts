import { useQuery } from "@tanstack/react-query";
import { listDevices } from "../services/session.ts";

export const useSessions = () => useQuery({ queryKey: ["sessions"], queryFn: listDevices });
