import type { GoalList } from "../../../api/types/GoalList";
import { read } from "../../../infrastructure/http/client.ts";

export const listGoals = () => read<GoalList>("/goals");
