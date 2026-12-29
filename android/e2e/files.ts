import { mkdirSync, writeFileSync } from "node:fs";
import { broker, brokerStatement, DEMO_STATEMENT, pdf, plugin, plum } from "../../web/e2e/files.ts";

/** Made-up files to import in the tests of the app: `node android/e2e/files.ts FOLDER`. Needs the packages of the web. */
const folder = process.argv[2]!;
mkdirSync(folder, { recursive: true });
writeFileSync(`${folder}/statement.pdf`, pdf(DEMO_STATEMENT, "123456"));
writeFileSync(`${folder}/demo-2.keel`, plugin({ version: "2.0.0", author: "Alice" }));
writeFileSync(`${folder}/broker.keel`, broker());
writeFileSync(`${folder}/broker.pdf`, pdf(brokerStatement("36")));
writeFileSync(`${folder}/plum.keel`, plum());
