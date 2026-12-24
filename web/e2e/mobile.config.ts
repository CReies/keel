import { devices } from "@playwright/test";
import { configure } from "./configure.ts";

export default configure("mobile", 8099, devices["Pixel 7"]!);
