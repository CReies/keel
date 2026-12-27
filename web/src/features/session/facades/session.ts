import { useWrite } from "../../../infrastructure/query/write.ts";
import { useQuery } from "@tanstack/react-query";
import { saved } from "../../../infrastructure/query/saved.ts";
import { receive } from "../../../infrastructure/storage/session.ts";
import { readSession, signIn, setUp, signOut, changePerson, changePassword } from "../services/session.ts";

export const useSession = () => useQuery(saved(["session"], async () => receive(await readSession())));

export const useSignIn = () => useWrite(signIn);
export const useSetUp = () => useWrite(setUp);
export const useSignOut = () => useWrite(signOut);
export const useChangePerson = () => useWrite(changePerson);
export const useChangePassword = () => useWrite(changePassword);
