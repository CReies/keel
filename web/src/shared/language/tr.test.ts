import { afterEach, expect, test } from "vitest";
import { pieces } from "./fill.ts";
import { languageFor } from "./languages.ts";
import { plural, setCatalog, tr } from "./tr.ts";

afterEach(() => setCatalog({ texts: {}, plurals: {} }));

test("a text without a translation stays in Spanish, with its values in place", () => {
  setCatalog({ texts: { "Quedan {count} de {amount}": "{amount}, {count} left" }, plurals: {} });
  expect(tr("Quedan {count} de {amount}", { count: 3, amount: "$ 5" })).toBe("$ 5, 3 left");
  expect(tr("Hola, {name}", { name: "Ana" })).toBe("Hola, Ana");
  // A value is not looked into: it may have been written by a person.
  expect(tr("{a}{b}", { a: "{b}", b: "x" })).toBe("{b}x");
});

test("what is counted has the forms of its language", () => {
  expect([plural(1, "mes", "meses"), plural(2, "mes", "meses"), plural(0, "cuota")]).toEqual(["mes", "meses", "cuotas"]);
  setCatalog({ texts: {}, plurals: { mes: { one: "month", other: "months" } } });
  expect([plural(1, "mes", "meses"), plural(2, "mes", "meses")]).toEqual(["month", "months"]);
});

test("a device gets the first language Keel speaks, or English", () => {
  expect([["fr-CA", "en"], ["pt-BR", "de-AT"], ["pt-BR"], []].map(languageFor)).toEqual(["fr", "de", "en", "en"]);
});

test("the pieces of a text are in order, with the names of its values between them", () => {
  expect(pieces("Vence el {date}, {when}.")).toEqual(["Vence el ", "date", ", ", "when", "."]);
});
