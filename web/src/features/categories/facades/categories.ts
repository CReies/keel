import { useQuery } from "@tanstack/react-query";
import { saved } from "../../../infrastructure/query/saved.ts";
import { useWrite } from "../../../infrastructure/query/write.ts";
import { changeCategory, createCategory, listCategories } from "../services/categories.ts";

export const categoriesQuery = () => saved(["categories"], listCategories);
export const useCategories = () => useQuery(categoriesQuery());
export const useCreateCategory = () => useWrite(createCategory);
export const useChangeCategory = () => useWrite(changeCategory);
