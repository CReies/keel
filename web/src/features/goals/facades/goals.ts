import { useQuery } from "@tanstack/react-query";
import { saved } from "../../../infrastructure/query/saved.ts";
import { listGoals } from "../services/goals.ts";

export const goalsQuery = () => saved(["goals"], listGoals);
export const useGoals = () => useQuery(goalsQuery());
