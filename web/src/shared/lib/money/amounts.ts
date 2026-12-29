import { createPreference } from "../device/preference.ts";

/** Whether the amounts are seen on this device. */
export const [useAmountVisibility, setAmountVisibility, readAmountVisibility] = createPreference("keel-amounts", ["visible", "hidden"], () => {});
