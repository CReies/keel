import { COMPANIONS, FRAMES, type CompanionId, type Frame, type Kind } from "./companions.ts";

export type State = "walk" | "run" | "fall" | "sit" | "lie" | "squat" | "poke" | "held";
export type Mood = "calm" | "thinking" | "asking" | "happy";

/** Which picture it has: `clock` is since it is in that state and `age` since it is there. */
export function frameOf(p: { state: State; clock: number; age: number; kind: Kind; mood: Mood; isTalking: boolean; isStill: boolean }): Frame {
  const every = (frames: Frame[], rate: number) => frames[Math.floor(p.clock * rate) % frames.length]!;
  switch (p.state) {
    case "walk": return every(["walk0", "walk1", "walk2", "walk3"], 8);
    case "run": return every(["run0", "run1"], 12);
    case "fall": return "fall";
    case "squat": return "squat";
    case "held": return every(["held0", "held1"], 7);
    case "lie": return every(["sleep0", "sleep1"], 1);
    case "poke": return p.kind === "dragon" ? "roar" : "happy";
    case "sit": break;
  }
  if (p.isStill) return "sit0";
  if (p.mood === "thinking") return "think";
  if (p.isTalking) return every(["talk", "sit0"], 6);
  return p.age % 3.7 < 0.14 ? "blink" : every(["sit0", "sit0", "sit0", "sit1"], 2);
}

/** Where each one is in its picture. */
export const cellOf = (frame: Frame, id: CompanionId) => ({ column: FRAMES.indexOf(frame), row: COMPANIONS.findIndex((c) => c.id === id) });
