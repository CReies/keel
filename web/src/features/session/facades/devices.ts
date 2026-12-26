import { useWrite } from "../../../infrastructure/query/write.ts";
import { useQuery } from "@tanstack/react-query";
import { listDevices, closeDevice } from "../services/session.ts";

export const useSessions = () => useQuery({ queryKey: ["sessions"], queryFn: listDevices });

export const useCloseDevice = () => useWrite(closeDevice);
