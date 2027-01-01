import { Dexie, type EntityTable } from "dexie";
import { type Keel, Vault } from "keel-browser";
import { DriveError, DriveFolder } from "../drive/files.ts";
import { Remembered } from "../drive/remembered.ts";
import { type Lock, type Membership, type Memory, Sharing } from "../drive/sharing.ts";
import type { Asked, Sharing as Message } from "./messages.ts";
import { emptyShelf, shelf } from "./shelf.ts";

/** Does something with Keel when it is its turn. Drive is slow: nobody waits for it with the turn taken. */
type WithKeel = <T>(f: (keel: Keel) => T | Promise<T>) => Promise<T>;

const db = new Dexie("keel-sharing") as Dexie & { member: EntityTable<Membership & { id: "me" }, "id"> };
db.version(1).stores({ member: "id" });

const memory: Memory = {
  load: () => db.member.get("me"),
  save: async (m) => void (await db.member.put({ ...m, id: "me" })),
};

const lock: Lock = {
  create(phrase) {
    const { keyring, code, vault } = made(Vault.create(phrase));
    return { key: vault.key(), keyring, code };
  },
  unlock: (keyring, phrase) => Vault.unlock(keyring, phrase).key(),
  recover: (keyring, code) => Vault.recover(keyring, code).key(),
  vault(key) {
    const v = Vault.kept(key);
    return { seal: async (name, bytes) => v.seal(name, bytes), open: async (name, bytes) => v.open(name, bytes) };
  },
};
const made = (n: ReturnType<typeof Vault.create>) => ({ keyring: n.keyring, code: n.code, vault: n.vault() });

let sharing: Sharing | undefined;
const sharingWith = (withKeel: WithKeel) =>
  (sharing ??= new Sharing(
    {
      device: () => withKeel((k) => k.device()),
      follow: (name, replaced) =>
        withKeel((k) => {
          if (replaced) k.keep();
          k.follow(name);
        }),
      async leave() {
        await withKeel((k) => k.leave());
        await emptyShelf().catch(() => {});
      },
      mine: (device, isFirst) => ({
        device,
        isFirst,
        wrote: (after) => withKeel((k) => k.wrote(after)),
        join: (copy, others) => withKeel((k) => k.join(copy, others)),
        copy: (last) => withKeel((k) => (k.wrote(last).length ? undefined : k.copy_to_share())),
      }),
    },
    memory,
    lock,
  ));

/** The same folder while it is the same token, that lasts an hour. */
let folder: { token: string; files: Remembered } | undefined;
function folderOf(token: string) {
  if (folder?.token !== token) folder = { token, files: new Remembered(new DriveFolder(() => token), shelf) };
  return folder.files;
}

export const isSharing = <T extends Asked>(d: T): d is T & Message => ["member", "state", "close", "begin", "enter", "sync", "copies", "openCopy", "leave", "erase"].includes(d.what);

async function doIt(d: Message, s: Sharing) {
  if (d.what === "member") return s.isMember();
  if (d.what === "close") return s.close(d.phrase);
  if (d.what === "begin") return s.begin();
  if (d.what === "state") return s.state(folderOf(d.token));
  if (d.what === "leave") return s.leave();
  if (d.what === "copies") return s.copies(folderOf(d.token));
  if (d.what === "openCopy") return s.openCopy(folderOf(d.token), d.name);
  if (d.what === "erase") return s.erase(folderOf(d.token));
  if (d.what === "enter") return s.enter(folderOf(d.token), d.how);
  return s.run(folderOf(d.token));
}

// One after another: two synchronizations at once would upload the same thing.
let last: Promise<unknown> = Promise.resolve();

/** What fails at Drive is told with one word. */
export function share(d: Message, withKeel: WithKeel): Promise<unknown> {
  const mine = last.then(() => doIt(d, sharingWith(withKeel)));
  last = mine.catch(() => {});
  return mine.catch((e: unknown) => {
    throw e instanceof DriveError ? new Error(e.reason) : e;
  });
}
