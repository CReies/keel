import type { Frame } from "../../../api/types/companion/Frame";
import { tr } from "../../../shared/language/tr.ts";

/** Who Keel has to keep the Banker company. The app has the same ones, in `Pets.kt`. */
export const COMPANIONS = [
  { id: "mutt", name: tr("Criollo"), kind: "dog" },
  { id: "collie", name: tr("Border collie"), kind: "dog" },
  { id: "tabby", name: tr("Atigrado"), kind: "cat" },
  { id: "calico", name: tr("Carey"), kind: "cat" },
  { id: "siamese", name: tr("Siamés"), kind: "cat" },
  { id: "dragon", name: tr("Dragón"), kind: "dragon" },
] as const;
export type CompanionId = (typeof COMPANIONS)[number]["id"];
export type Kind = (typeof COMPANIONS)[number]["kind"];

/** Of a frame, in its pixels. */
export const WIDTH = 32;
export const HEIGHT = 26;
/** One after another in the picture, a row for each companion. `scripts/companions.ts` draws them in this order. */
export const FRAMES = ["walk0", "walk1", "walk2", "walk3", "run0", "run1", "sit0", "sit1", "blink", "talk", "think", "sleep0", "sleep1", "held0", "held1", "fall", "happy", "squat", "roar"] as const satisfies readonly Frame[];
/** Under them all, what they leave behind. */
export const EXTRAS = ["poop", "fire0", "fire1", "heart", "sleepy", "spark"] as const;
export type Extra = (typeof EXTRAS)[number];
