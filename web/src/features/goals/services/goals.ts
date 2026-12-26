import type { Goal } from "../../../api/types/Goal";
import type { GoalClosingInput } from "../../../api/types/GoalClosingInput";
import type { GoalData } from "../../../api/types/GoalData";
import type { GoalList } from "../../../api/types/GoalList";
import type { GoalShare } from "../../../api/types/GoalShare";
import type { NewGoal } from "../../../api/types/NewGoal";
import { read, request } from "../../../infrastructure/http/client.ts";

export const listGoals = () => read<GoalList>("/goals");
export const createGoal = (d: NewGoal) => request<Goal>("POST", "/goals", d);
export const changeGoal = (g: Goal, d: GoalData) => request<Goal>("PUT", `/goals/${g.id}`, { ...d, version: g.version });
export const deleteGoal = (g: Goal) => request<null>("DELETE", `/goals/${g.id}?version=${g.version}`);
export const shareOut = (g: Goal, shares: GoalShare[]) => request<Goal>("PUT", `/goals/${g.id}/shares`, { version: g.version, shares });
export const closeGoal = (g: Goal, d: GoalClosingInput) => request<Goal>("PUT", `/goals/${g.id}/closing`, d);
export const reopenGoal = (g: Goal) => request<Goal>("DELETE", `/goals/${g.id}/closing`);
