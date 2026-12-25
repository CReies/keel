import { useQuery } from "@tanstack/react-query";
import { saved } from "../../../infrastructure/query/saved.ts";
import { receive } from "../../../infrastructure/storage/session.ts";
import { readSession } from "../services/session.ts";

export const useSession = () => useQuery(saved(["session"], async () => receive(await readSession())));
