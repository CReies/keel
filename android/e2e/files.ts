import { mkdirSync, writeFileSync } from "node:fs";
import { NEQUI_STATEMENT, pdf } from "../../web/e2e/files.ts";

/** Made-up files to import in the tests of the app: `node android/e2e/files.ts FOLDER`. Needs the packages of the web. */
const folder = process.argv[2]!;
mkdirSync(folder, { recursive: true });
writeFileSync(`${folder}/statement.pdf`, pdf(NEQUI_STATEMENT, "123456"));
