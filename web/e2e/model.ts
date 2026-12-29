import { createServer, type IncomingMessage } from "node:http";
import type { AddressInfo } from "node:net";

type Part = { type: string; text?: string };
type Message = { role: string; content: string | Part[] };

const read = async (req: IncomingMessage) => {
  const parts: Buffer[] = [];
  for await (const p of req) parts.push(p as Buffer);
  return Buffer.concat(parts).toString("latin1");
};

/**
 * Answers like a provider, without understanding anything: the tests never go out to the internet.
 * «Lunch 25000 from Wallet» proposes an expense, as does explaining a notification of the bank; «no, 22000» corrects the last one, and «fail» fails once.
 */
export async function startModel() {
  let heard = "";
  const failed = new Set<string>();
  const server = createServer(async (req, res) => {
    const body = await read(req);
    const answer = (v: unknown, status = 200) => res.writeHead(status, { "content-type": "application/json" }).end(JSON.stringify(v));
    if (req.url === "/heard") {
      heard = JSON.parse(body).text;
      return answer({});
    }
    if (req.url === "/audio/transcriptions") return answer({ text: heard });
    // Also a Discord that knows a bot and never lets it listen.
    if (req.url === "/applications/@me") return req.headers.authorization === "Bot made-up-token" ? answer({ id: "900", bot: { username: "Banker de prueba" } }) : answer({}, 401);
    if (req.url === "/gateway/bot") return answer({}, 500);
    // And a Telegram that knows a bot and never has anything to tell.
    if (req.url?.startsWith("/bot")) {
      if (!req.url.startsWith("/bot900:made-up/")) return answer({ ok: false }, 401);
      if (req.url.endsWith("/getUpdates")) return answer({ ok: false }, 500);
      return answer({ ok: true, result: { id: 900, username: "made_up_bot" } });
    }
    const messages: Message[] = JSON.parse(Buffer.from(body, "latin1").toString("utf8")).messages;
    const last = messages.at(-1)!;
    const whole = typeof last.content === "string" ? last.content : (last.content.find((p) => p.type === "text")?.text ?? "");
    const text = whole.replace(/^\(photos? [\d, ]+\) ?/, "");
    const say = (content: string, call?: object) =>
      setTimeout(() => answer({
        choices: [{ message: { role: "assistant", content, ...(call && { tool_calls: [{ id: "c1", type: "function", function: { name: "propose_transaction", arguments: JSON.stringify(call) } }] }) } }],
        usage: { prompt_tokens: 2000, completion_tokens: 100 },
      }), 250);
    if (last.role === "tool") return say(text.includes("possible_duplicates\":[{") ? "Ojo, se parece a uno que ya existe." : "Revisa y confirma.");
    if (text.startsWith("fail") && !failed.has(text)) {
      failed.add(text);
      return answer({ error: { code: "bad" } }, 400);
    }
    const fixed = /^no, (\d+)/.exec(text);
    const open = [...(messages[0]!.content as string).matchAll(/- Number (\d+): expense of .*, account (.*), category .*, description "(.*)"/g)].at(-1);
    if (fixed && open) return say("", { kind: "expense", amount: fixed[1], account: open[2], description: open[3], corrects: Number(open[1]) });
    const said = /^(.+) (\d+) from (.+)$/.exec(text);
    if (said) return say("", { kind: "expense", amount: said[2], account: said[3], description: said[1], category: "Comida" });
    const notice = /\nGasto de ([\d.,]+) .*\nEsto fue: (.+)$/.exec(text);
    if (notice) return say("", { kind: "expense", amount: notice[1]!.replaceAll(".", "").replace(",", "."), account: "Wallet", description: notice[2], category: "Juegos" });
    return say(`Dijiste: ${text}`);
  });
  await new Promise<void>((ready) => server.listen(0, "127.0.0.1", ready));
  return { url: `http://127.0.0.1:${(server.address() as AddressInfo).port}`, close: () => server.close() };
}
