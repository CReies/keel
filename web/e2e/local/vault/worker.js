// Locks with a phrase and opens as another device would. It answers what came out and how long the phrase took.
import init, { Vault } from "./keel_browser.js";

const PHRASE = "tres gatos en el balcón";
const why = (f) => {
  try {
    f();
    return "opened";
  } catch (e) {
    return e.message;
  }
};

addEventListener("message", async () => {
  await init();
  const made = Vault.create(PHRASE);
  const data = new TextEncoder().encode("Rent 1450000 ".repeat(9));
  const file = made.vault().seal("changes/a-1", data);
  const start = performance.now();
  const there = Vault.unlock(made.keyring, PHRASE);
  const took = performance.now() - start;
  const read = (v, name = "changes/a-1") => new TextDecoder().decode(v.open(name, file));
  const other = made.vault().rephrase(made.keyring, "cinco perros en la terraza");
  postMessage({
    took,
    code: made.code,
    hidden: !new TextDecoder("latin1").decode(file).includes("Rent"),
    keyringHidden: !new TextDecoder().decode(made.keyring).includes("gatos"),
    withPhrase: read(there),
    withCode: read(Vault.recover(made.keyring, made.code.toLowerCase())),
    kept: read(Vault.kept(there.key())),
    rephrased: read(Vault.unlock(other, "cinco perros en la terraza")),
    oldPhrase: why(() => Vault.unlock(other, PHRASE)),
    otherPhrase: why(() => Vault.unlock(made.keyring, "tres gatos en el tejado")),
    moved: why(() => read(there, "changes/a-2")),
    short: why(() => Vault.create("gatos")),
    damaged: why(() => Vault.unlock(new Uint8Array(3), PHRASE)),
  });
});
