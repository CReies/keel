import type { BrowserContext } from "@playwright/test";

type File = { id: string; name: string; bytes: Buffer };

/** Google as Keel sees it: the login window that says yes, and a hidden folder that all the browsers of the person share. */
export class Google {
  files: File[] = [];
  /** The names of those that were downloaded. */
  downloaded: string[] = [];
  private count = 0;
  /** What it answers instead, while the test wants it to fail. */
  answers: number | undefined;

  async reach(context: BrowserContext) {
    await context.route("https://accounts.google.com/gsi/client", (r) =>
      r.fulfill({
        contentType: "text/javascript",
        body: `globalThis.google = { accounts: { oauth2: {
          hasGrantedAllScopes: () => true,
          initTokenClient: (o) => ({ requestAccessToken: () => o.callback({ access_token: "made-up", expires_in: 3599 }) }),
        } } };`,
      }),
    );
    await context.route("https://www.googleapis.com/**", async (r) => {
      const q = r.request();
      const headers = { "access-control-allow-origin": "*", "access-control-allow-headers": "*", "access-control-allow-methods": "*" };
      if (q.method() === "OPTIONS") return r.fulfill({ status: 204, headers });
      if (this.answers) return r.fulfill({ status: this.answers, headers, body: "{}" });
      if (q.headers().authorization !== "Bearer made-up") return r.fulfill({ status: 401, headers, body: "{}" });
      const { pathname } = new URL(q.url());
      if (q.method() === "POST") {
        const body = q.postDataBuffer()!;
        const cut = /boundary=(.+)$/.exec(q.headers()["content-type"]!)![1]!;
        const second = body.indexOf("\r\n\r\n", body.indexOf("application/octet-stream")) + 4;
        const name = JSON.parse(/\{.*\}/.exec(body.subarray(0, second).toString())![0]).name as string;
        const id = `file${this.count++}`;
        this.files.push({ id, name, bytes: body.subarray(second, body.lastIndexOf(`\r\n--${cut}--`)) });
        return r.fulfill({ headers, json: { id } });
      }
      if (q.method() === "DELETE") {
        this.files = this.files.filter((f) => !pathname.endsWith(`/${f.id}`));
        return r.fulfill({ status: 204, headers });
      }
      const file = this.files.find((f) => pathname.endsWith(`/${f.id}`));
      if (file) {
        this.downloaded.push(file.name);
        return r.fulfill({ headers, body: file.bytes });
      }
      return r.fulfill({ headers, json: { files: this.files.map(({ id, name }) => ({ id, name })) } });
    });
  }
}
