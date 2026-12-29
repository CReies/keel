/** How the page was last seen in this browser, ready to put on before the rest of the page is read. */
const KEY = "keel-painted";
type Painted = { marks: Record<string, string | undefined>; style: string };

export const keepPainted = (painted: Painted) => localStorage.setItem(KEY, JSON.stringify(painted));

/** What reads the themes then checks it, and puts on what has changed since. */
export function showPainted() {
  const root = document.documentElement;
  root.dataset.theme = localStorage.getItem("keel-theme") ?? "system";
  try {
    const { marks, style } = JSON.parse(localStorage.getItem(KEY) ?? "{}") as Partial<Painted>;
    for (const [name, value] of Object.entries(marks ?? {})) if (value) root.setAttribute(name, value);
    if (style) root.style.cssText = style;
  } catch {
    // It is only to see it sooner.
  }
}
