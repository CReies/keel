import { useQuery } from "@tanstack/react-query";
import { listBackups } from "../services/backups.ts";

export const useBackups = () => useQuery({ queryKey: ["backups"], queryFn: listBackups });
