import { format } from "../../../shared/lib/money.ts";

/** Informative rate: it is not saved nor used in any calculation. */
export function rate(sent: number, sentCurrency: "COP" | "USD" | "EUR", received: number, receivedCurrency: "COP" | "USD" | "EUR") {
  const [pesos, foreign, m] = sentCurrency === "COP" ? [sent, received, receivedCurrency] : [received, sent, sentCurrency];
  const local = sentCurrency === "COP" ? sentCurrency : receivedCurrency;
  return `${format(Math.round((pesos / foreign) * 100), local)} por ${m}`;
}
