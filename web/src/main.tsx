import { loadLanguage } from "./shared/language/load.ts";
import { showPainted } from "./shared/lib/device/painted.ts";
import "./app/styles/index.css";

showPainted();

// The page comes after its language. The browser already has it: `scripts/preload.ts` asks for it from the start.
void loadLanguage().then(() => import("./app/bootstrap.tsx"));
