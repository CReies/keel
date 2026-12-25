import type { Category } from "../../../api/types/Category";
import type { CategoryKind } from "../../../api/types/CategoryKind";
import { PATIENCE, request } from "../../../infrastructure/http/client.ts";

export type NewCategory = { name: string; kind: CategoryKind; parent_id: string | null };
export type CategoryChange = { id: string; name: string; archived: boolean; parent_id: string | null };

export const listCategories = () => request<Category[]>("GET", "/categories", undefined, PATIENCE);
export const createCategory = (d: NewCategory) => request<Category>("POST", "/categories", d);
export const changeCategory = ({ id, name, archived, parent_id }: CategoryChange) =>
  request<Category>("PUT", `/categories/${id}`, { name, archived, place: { parent_id } });
