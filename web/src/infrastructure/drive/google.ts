/** Entering with Google, only to reach the hidden folder of Keel. The permission lasts an hour and lives in memory. */

type Token = { access_token?: string; expires_in?: number | string; error?: string };
type Client = { requestAccessToken: (o?: { prompt?: string }) => void };
type Oauth2 = {
  initTokenClient: (o: { client_id: string; scope: string; callback: (t: Token) => void; error_callback: (e: { type: string }) => void }) => Client;
  hasGrantedAllScopes: (t: Token, scope: string) => boolean;
};
declare global {
  var google: { accounts: { oauth2: Oauth2 } } | undefined;
}

const SCRIPT = "https://accounts.google.com/gsi/client";
const SCOPE = "https://www.googleapis.com/auth/drive.appdata";
/** It is not a secret: it only says to Google which page asks. */
const CLIENT = import.meta.env.VITE_GOOGLE_CLIENT ?? "";
/** So that it does not end in the middle of an upload. */
const MARGIN = 2 * 60_000;

/** `closed`: the person closed the window. `denied`: without the box of Drive. `offline`: Google did not load. */
export type LoginError = "closed" | "denied" | "blocked" | "offline";

let token: { value: string; until: number } | undefined;
export const currentToken = () => (token && Date.now() < token.until ? token.value : undefined);
/** Drive did not accept it any more. */
export const forgetToken = () => void (token = undefined);

let loading: Promise<void> | undefined;
/** Before the person presses: the browser only lets a window open right after the touch. */
export function loadGoogle() {
  loading ??= new Promise<void>((done, failed) => {
    const script = document.createElement("script");
    script.src = SCRIPT;
    script.addEventListener("load", () => done());
    script.addEventListener("error", () => {
      script.remove();
      loading = undefined;
      failed(new Error("offline"));
    });
    document.head.append(script);
  });
  return loading;
}

const REASONS: Record<string, LoginError> = { popup_closed: "closed", popup_failed_to_open: "blocked" };

/** Has to be called from a touch. */
export async function enter(): Promise<string> {
  const known = currentToken();
  if (known) return known;
  await loadGoogle();
  const { oauth2 } = globalThis.google!.accounts;
  return new Promise((done, failed) => {
    const fail = (why: LoginError) => failed(new Error(why));
    oauth2
      .initTokenClient({
        client_id: CLIENT,
        scope: SCOPE,
        error_callback: (e) => fail(REASONS[e.type] ?? "offline"),
        callback(t) {
          if (t.error || !t.access_token || !oauth2.hasGrantedAllScopes(t, SCOPE)) return fail("denied");
          token = { value: t.access_token, until: Date.now() + Number(t.expires_in) * 1000 - MARGIN };
          done(token.value);
        },
      })
      // Only the first time it asks for the permission.
      .requestAccessToken({ prompt: "" });
  });
}
