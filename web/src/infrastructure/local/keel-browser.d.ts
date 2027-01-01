/** What `crates/browser` leaves in `web/wasm`. Only the edition without a server carries it. */
declare module "keel-browser" {
  export default function init(): Promise<unknown>;
  export class Answer {
    status: number;
    kind: string;
    disposition: string;
    body: Uint8Array<ArrayBuffer>;
    free(): void;
  }
  export class Keel {
    static start(): Promise<Keel>;
    answer(method: string, path: string, kind: string | undefined, body: Uint8Array): Promise<Answer>;
    catch_up(): Promise<number>;
    copy(): Uint8Array<ArrayBuffer>;
    copy_to_share(): Uint8Array<ArrayBuffer>;
    before(): Uint8Array<ArrayBuffer> | undefined;
    restore(bytes: Uint8Array): Promise<void>;
    follow(name: string): void;
    device(): string | undefined;
    keep(): void;
    leave(): void;
    refused(): string;
    forget(device: string, number: number): Promise<void>;
    wrote(after: number): Uint8Array[];
    join(copy: Uint8Array | undefined, others: Uint8Array[]): Promise<number>;
  }
  /** Its errors are one word: `wrong`, `damaged`, `newer`, `short` or `device`. */
  export class Vault {
    static create(phrase: string): { keyring: Uint8Array; code: string; vault(): Vault };
    static unlock(keyring: Uint8Array, phrase: string): Vault;
    static recover(keyring: Uint8Array, code: string): Vault;
    static kept(key: Uint8Array): Vault;
    key(): Uint8Array;
    rephrase(keyring: Uint8Array, phrase: string): Uint8Array;
    seal(name: string, data: Uint8Array): Uint8Array;
    open(name: string, file: Uint8Array): Uint8Array;
  }
}
