import type { BackupFile } from "../../../api/types/settings/BackupFile";
import { request } from "../../../infrastructure/http/client.ts";

export const listBackups = () => request<BackupFile[]>("GET", "/backups");

export const startOver = () => request("POST", "/start-over");
export const createBackup = () => request<BackupFile[]>("POST", "/backups");
