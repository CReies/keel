import { devices } from "@playwright/test";
import { configure } from "./configure.ts";

export default configure("desktop", 8098, { ...devices["Desktop Chrome"], viewport: { width: 1360, height: 850 } });
