import { expect, test } from "vitest";
import { decode } from "./files.ts";

const SPANISH = "Descripción;áéíóú ÁÉÍÓÚ ñÑ üÜ ¿¡;Dinámico";
const utf16 = (text: string, little: boolean) => {
  const data = new DataView(new ArrayBuffer(2 + text.length * 2));
  [..."\ufeff" + text].forEach((c, i) => data.setUint16(i * 2, c.charCodeAt(0), little));
  return data.buffer;
};

test("reads the accents in each encoding a file may come in", () => {
  const utf8 = new TextEncoder();
  expect(decode(utf8.encode(SPANISH))).toBe(SPANISH);
  expect(decode(utf8.encode("\ufeff" + SPANISH))).toBe(SPANISH);
  expect(decode(Uint8Array.from(SPANISH, (c) => c.charCodeAt(0)))).toBe(SPANISH);
  // "Unicode text" in Excel.
  expect(decode(utf16(SPANISH, true))).toBe(SPANISH);
  expect(decode(utf16(SPANISH, false))).toBe(SPANISH);
});

test("an accent written apart from its letter is the same letter", () => {
  expect(decode(new TextEncoder().encode(SPANISH.normalize("NFD")))).toBe(SPANISH);
});
