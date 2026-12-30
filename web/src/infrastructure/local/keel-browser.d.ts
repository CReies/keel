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
    before(): Uint8Array<ArrayBuffer> | undefined;
    restore(bytes: Uint8Array): Promise<void>;
  }
}
