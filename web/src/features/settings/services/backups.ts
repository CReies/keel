import type { BackupFile } from "../../../api/types/BackupFile";
import { request } from "../../../infrastructure/http/client.ts";

export const listBackups = () => request<BackupFile[]>("GET", "/backups");
