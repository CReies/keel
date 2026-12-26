import { useQuery } from "@tanstack/react-query";
import { listImports } from "../services/imports.ts";

export const useImports = () => useQuery({ queryKey: ["imports"], queryFn: listImports });
