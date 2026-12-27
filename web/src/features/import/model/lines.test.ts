import { expect, test } from "vitest";
import { toLines, type Chunk } from "./lines.ts";

const t = (str: string, x: number, y: number, width = str.length * 5, rotation = 0): Chunk => ({
  str, width, height: 10, transform: [rotation ? 0 : 10, rotation, -rotation, rotation ? 0 : 10, x, y],
});

test("orders the lines even if the PDF brings them shuffled", () => {
  expect(toLines([t("$ 200", 300, 700), t("Total", 10, 650), t("01 feb", 10, 701), t("Pago", 100, 700)])).toEqual(["01 feb Pago $ 200", "Total"]);
});

test("joins the adjoining chunks of one word", () => {
  expect(toLines([t("North", 10, 700), t("ba", 30, 700), t("nk", 40.5, 700), t(" ", 60, 700)])).toEqual(["Northbank"]);
});

test("joins the accents to their letters", () => {
  const spanish = "Devolución año pingüino DINÁMICO";
  expect(toLines([t(spanish.normalize("NFD"), 10, 700)])).toEqual([spanish]);
});

test("discards rotated text", () => {
  expect(toLines([t("Sello", 10, 700, 25, 10), t("Saldo", 10, 600)])).toEqual(["Saldo"]);
});
