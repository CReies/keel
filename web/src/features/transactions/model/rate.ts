import type { Currency } from "../../../api/types/shared/Currency";
import { format } from "../../../shared/lib/money/money.ts";
import { tr } from "../../../shared/language/tr.ts";

/** Informative rate: it is not saved nor used in any calculation. How much of the one that is worth less makes one of the other. */
export function rate(sent: number, sentCurrency: Currency, received: number, receivedCurrency: Currency) {
  const [many, small, few, big] = sent >= received ? [sent, sentCurrency, received, receivedCurrency] : [received, receivedCurrency, sent, sentCurrency];
  return tr("{amount} por {big}", { amount: format(Math.round((many / few) * 100), small), big });
}
