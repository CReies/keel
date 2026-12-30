import { send } from "./keel.ts";

const nameIn = (disposition: string) => {
  const long = /filename\*=UTF-8''([^;]+)/i.exec(disposition)?.[1];
  return long ? decodeURIComponent(long) : /filename="?([^";]+)"?/i.exec(disposition)?.[1];
};

export function save(blob: Blob, name: string) {
  const a = document.createElement("a");
  a.href = URL.createObjectURL(blob);
  a.download = name;
  a.click();
  setTimeout(() => URL.revokeObjectURL(a.href), 60_000);
}

async function open(path: string) {
  const r = await send(path);
  if (r.ok) save(await r.blob(), nameIn(r.headers.get("Content-Disposition") ?? "") ?? "keel");
}

/** The links to files of Keel have nobody to answer them: they are saved from here. */
export const openLinks = () =>
  document.addEventListener("click", (e) => {
    const link = (e.target as Element).closest?.("a[href^='/api/']");
    if (!link) return;
    e.preventDefault();
    void open(link.getAttribute("href")!);
  });
