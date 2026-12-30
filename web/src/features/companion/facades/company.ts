import { useSyncExternalStore } from "react";
import { createPreference } from "../../../shared/lib/device/preference.ts";
import { notifyDots } from "../../../shared/lib/toasts.ts";
import { changeLook, useLook } from "../../appearance/facades/look.ts";
import { chosen, companyOf, eggsOf, ENOUGH, isUnlocked, oneMore, type Company } from "../model/company.ts";
import type { Mood } from "../model/pictures.ts";
import { tr } from "../../../shared/language/tr.ts";

export const useCompany = (): Company & { unlocked: boolean; eggs: number } => {
  const look = useLook();
  return { ...companyOf(look), unlocked: isUnlocked(look), eggs: eggsOf(look) };
};
/** How the Banker is called, and how something is told to it. */
export function useBankerName() {
  const { name } = companyOf(useLook());
  return { name: name ?? tr("Banker"), to: name ? tr("a {name}", { name }) : tr("al Banker"), the: name ?? tr("El Banker") };
}

export const choose = (name: string, companion: string | undefined) => changeLook(chosen(name, companion));

export function useFindEgg() {
  const look = useLook();
  return () => {
    changeLook(oneMore(look));
    notifyDots(eggsOf(look) + 1, ENOUGH);
  };
}

/** Whether it walks around on this device. */
export const [useOut, setOut] = createPreference("keel-companion", ["out", "away"], () => {});

let mood: Mood = "calm";
let listeners: (() => void)[] = [];
/** What is going on in the chat, for whoever keeps it company. */
export function setMood(next: Mood) {
  mood = next;
  listeners.forEach((f) => f());
}
const subscribe = (f: () => void) => {
  listeners = [...listeners, f];
  return () => void (listeners = listeners.filter((x) => x !== f));
};
export const useMood = () => useSyncExternalStore(subscribe, () => mood);

let isTalking = false;
/** Whether they are writing to the Banker over another page, so that who keeps it company comes too. */
export function setTalking(next: boolean) {
  isTalking = next;
  listeners.forEach((f) => f());
}
export const useTalking = () => useSyncExternalStore(subscribe, () => isTalking);
