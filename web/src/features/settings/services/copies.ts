import { copy, restore as putBack } from "../../../infrastructure/local/keel.ts";
import { save } from "../../../infrastructure/local/links.ts";

export async function download(name: string) {
  save(new Blob([await copy()], { type: "application/vnd.sqlite3" }), name);
}

export const restore = (file: File) => putBack(file);
