import { Dexie, type EntityTable } from "dexie";
import type { Shelf } from "../drive/remembered.ts";

const db = new Dexie("keel-drive") as Dexie & { files: EntityTable<{ name: string; bytes: Uint8Array }, "name"> };
db.version(1).stores({ files: "name" });

/** The files of Drive that this browser already has. They are sealed here too. */
export const shelf: Shelf = {
  names: () => db.files.toCollection().primaryKeys(),
  get: async (name) => (await db.files.get(name))?.bytes,
  put: async (name, bytes) => void (await db.files.put({ name, bytes })),
  remove: (names) => db.files.bulkDelete(names),
};

/** Whoever no longer shares does not need them. */
export const emptyShelf = () => db.files.clear();
