import { copy, copyBefore, restore as putBack } from "../../../infrastructure/local/keel.ts";
import { checkDevice } from "../../../infrastructure/local/devices.ts";
export { askToKeep, isKept } from "../../../infrastructure/local/kept.ts";
import { save } from "../../../infrastructure/local/links.ts";

const saveCopy = (bytes: Uint8Array<ArrayBuffer>, name: string) => save(new Blob([bytes], { type: "application/vnd.sqlite3" }), name);

export const download = async (name: string) => saveCopy(await copy(), name);

/** Whether there was one. */
export async function downloadBefore(name: string) {
  const bytes = await copyBefore();
  if (bytes) saveCopy(bytes, name);
  return !!bytes;
}

export async function restore(file: File) {
  await putBack(file);
  await checkDevice();
}
