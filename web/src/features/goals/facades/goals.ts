import { useQuery } from "@tanstack/react-query";
import type { Goal } from "../../../api/types/goals/Goal";
import type { GoalClosingInput } from "../../../api/types/goals/GoalClosingInput";
import type { GoalData } from "../../../api/types/goals/GoalData";
import type { GoalShare } from "../../../api/types/goals/GoalShare";
import { saved } from "../../../infrastructure/query/saved.ts";
import { useWrite } from "../../../infrastructure/query/write.ts";
import { changeGoal, closeGoal, createGoal, deleteGoal, listGoals, reopenGoal, shareOut } from "../services/goals.ts";

export const goalsQuery = () => saved(["goals"], listGoals);
export const useGoals = () => useQuery(goalsQuery());

export const useCreateGoal = () => useWrite(createGoal);
export const useChangeGoal = (g: Goal) => useWrite((d: GoalData) => changeGoal(g, d));
export const useDeleteGoal = (g: Goal) => useWrite(() => deleteGoal(g));
export const useShareOut = (g: Goal) => useWrite((shares: GoalShare[]) => shareOut(g, shares));
export const useCloseGoal = (g: Goal) => useWrite((d: GoalClosingInput) => closeGoal(g, d));
export const useReopenGoal = (g: Goal) => useWrite(() => reopenGoal(g));
