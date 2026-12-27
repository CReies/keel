import { useWrite } from "../../../infrastructure/query/write.ts";
import { useQuery } from "@tanstack/react-query";
import { listBackups, startOver, createBackup } from "../services/backups.ts";

export const useBackups = () => useQuery({ queryKey: ["backups"], queryFn: listBackups });

export const useStartOver = () => useWrite(startOver);
export const useCreateBackup = () => useWrite(createBackup);
