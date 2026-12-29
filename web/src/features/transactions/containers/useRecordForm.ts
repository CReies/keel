import { useDeleteTransaction, useRestore, useSaveTransaction } from "../facades/changes.ts";
import { useAttachments, changeFiles, discard, takeBack } from "../facades/pending.ts";
import type { NewFile } from "../../../shared/lib/pending.ts";
import { useEffect, useState, type FormEvent } from "react";
import { useAccounts } from "../../accounts/facades/accounts.ts";
import { useRates } from "../../investments/facades/rates.ts";
import { useSuggestions } from "../facades/transactions.ts";
import { useCategories } from "../../categories/facades/categories.ts";
import type { TransactionInput } from "../../../api/types/transactions/TransactionInput";
import type { Transaction } from "../../../api/types/transactions/Transaction";
import type { Split } from "../../../api/types/transactions/Split";
import type { TransactionKind } from "../../../api/types/transactions/TransactionKind";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { parseAmount, toInput } from "../../../shared/lib/money/money.ts";
import { today } from "../../../shared/lib/dates.ts";
import { newId } from "../../../shared/lib/id.ts";
import { cardErrors, detailFor, draftOf } from "../model/card.ts";
import { fromMain, toMain } from "../../../shared/lib/money/decimal.ts";
import { KIND_NAME } from "../model/transactions.ts";
import { type EditableSplit } from "../ui/RecordFields.tsx";
import { accountChoices, cardPurpose, categoryChoices, noticeFor, splitProblem } from "../model/record.ts";
import { roundIn } from "../../../shared/lib/money/currencies.ts";
import { isTaxed, mainCurrency } from "../../../shared/lib/region.ts";
import { tr } from "../../../shared/language/tr.ts";

/** Data a new transaction starts with. */
export interface Draft {
  kind: "expense" | "income" | "transfer";
  amount: number;
  account_id?: string;
  to_account_id?: string;
  date: string;
  description?: string;
  category_id?: string | null;
}

export interface FormProps {
  tx: Transaction | undefined;
  draft: Draft | undefined;
  draftId: string;
  proposal: boolean;
  amountRef: React.RefObject<HTMLInputElement | null>;
  /** Whether there is something written that would be lost. */
  onDirty: (dirty: boolean) => void;
  onDone: () => void;
}

const SAVED: Record<TransactionKind, string> = {
  expense: tr("Gasto guardado"),
  income: tr("Ingreso guardado"),
  transfer: tr("Transferencia guardada"),
  adjustment: tr("Ajuste guardado"),
  opening: tr("Saldo inicial guardado"),
};

/** What the form starts with from a transaction that already exists. */
function partsOf(tx: Transaction | undefined) {
  const mainEntries = tx?.entries.filter((p) => p.role === "main") ?? [];
  const [source, second] = mainEntries;
  const arrival = tx?.kind === "transfer" ? second : undefined;
  const divided = !arrival && mainEntries.length > 1;
  const signed = tx?.kind === "adjustment" || tx?.kind === "opening";
  // The sign that subtracts from an expense or an income means it is a refund.
  const ownSign = tx?.kind === "expense" ? -1 : 1;
  const total = mainEntries.reduce((a, p) => a + p.amount, 0) * ownSign;
  const initial = signed ? total : Math.abs(arrival ? source!.amount : total);
  return { mainEntries, source, arrival, divided, signed, ownSign, total, initial };
}

/** Tells whether what is written is still what there was at the beginning. */
function useUnsaved(onDirty: (dirty: boolean) => void, values: unknown[]) {
  const written = JSON.stringify(values);
  const [untouched] = useState(written);
  const dirty = written !== untouched;
  useEffect(() => {
    onDirty(dirty);
    return () => onDirty(false);
  }, [dirty, onDirty]);
}

export function useRecordForm({ tx, draft, draftId, proposal, amountRef, onDirty, onDone }: FormProps) {
  const { data: allAccounts = [], isSuccess } = useAccounts();
  const { data: categories = [] } = useCategories();
  const { data: suggestions } = useSuggestions();

  const { mainEntries, source, arrival, divided, signed, ownSign, total, initial } = partsOf(tx);
  const [kind, setKind] = useState<TransactionKind>(tx?.kind ?? draft?.kind ?? "expense");
  const [refund, setRefund] = useState(!arrival && !signed && total < 0);
  const draftAmount = draft ? toInput(draft.amount) : "";
  const [amount, setAmount] = useState(tx ? toInput(initial) : draftAmount);
  const [splits, setSplits] = useState<EditableSplit[]>(
    divided ? mainEntries.map((p) => ({ key: newId(), category: p.category_id ?? "", amount: toInput(p.amount * ownSign * (total < 0 ? -1 : 1)) })) : [],
  );
  const [toDate, setToDate] = useState(arrival?.date ?? "");
  const [toAmount, setToAmount] = useState(arrival ? toInput(arrival.amount) : "");
  const [chosenAccount, setAccount] = useState(source?.account_id ?? draft?.account_id);
  const [chosenTarget, setTarget] = useState(arrival?.account_id ?? draft?.to_account_id);
  const [category, setCategory] = useState((divided ? null : source?.category_id) ?? draft?.category_id ?? "");
  const [description, setDescription] = useState(tx?.description ?? draft?.description ?? "");
  const [date, setDate] = useState(tx?.date ?? draft?.date ?? today());
  const [note, setNote] = useState(tx?.note ?? "");
  const [tags, setTags] = useState(tx?.tags.join(", ") ?? "");
  const paidTax = tx?.entries.some((p) => p.role === "gmf");
  const [chosenGmf, setGmf] = useState(paidTax);
  const [card, setCard] = useState(() => draftOf(tx?.card));
  const [submitted, setSubmitted] = useState(false);
  const [added, setAdded] = useState<NewFile[]>([]);
  const [removed, setRemoved] = useState<string[]>([]);
  const [reading, setReading] = useState(false);
  const files = useAttachments(tx, added, removed);

  useUnsaved(onDirty, [
    kind, refund, amount, splits.map((s) => [s.category, s.amount]), toDate, toAmount, chosenAccount, chosenTarget,
    category, description, date, note, tags, chosenGmf, card, added.length, removed.length,
  ]);

  // Version zero: it is still waiting on this device.
  const waiting = tx?.version === 0 && !proposal;
  const save = useSaveTransaction(tx, proposal, added);
  const deletion = useDeleteTransaction();
  const undo = useRestore();

  const { accounts, account, others, target } = accountChoices(allAccounts, kind, mainEntries, chosenAccount, chosenTarget, suggestions?.account_id);
  const isTransfer = kind === "transfer";
  const hasCategory = kind === "expense" || kind === "income";
  const changesCurrency = isTransfer && target && account && target.currency !== account.currency;
  const main = mainCurrency();
  // With the main currency on one side, the official rate suggests the other. What really arrived is typed.
  const { data: rates } = useRates(date, Boolean(changesCurrency));
  const foreign = account?.currency === main ? target?.currency : account?.currency;
  const official = changesCurrency && [account.currency, target.currency].includes(main) ? rates?.find((r) => r.currency === foreign) : undefined;
  // What already paid it keeps it, even if there is no tax anymore.
  const paysGmf = (kind === "expense" || isTransfer) && (isTaxed(account?.currency) || paidTax === true) && (account?.kind !== "card" || account.charges_gmf);
  const gmf = paysGmf && !refund && (chosenGmf ?? account?.charges_gmf ?? false);

  const cardUse = cardPurpose(kind, account, target, refund, tx);
  const cardId = cardUse === "payment" && isTransfer ? target?.id : account?.id;
  const cardProblems = cardErrors(cardUse, card);

  const value = parseAmount(amount);
  const toValue = parseAmount(toAmount);
  const convert = account?.currency === main ? fromMain : toMain;
  const suggested = official && target && value ? roundIn(convert(value, official.rate), target.currency) : 0;
  const amountError = value === null || (!value && kind !== "opening") ? tr("Escribe el monto.") : undefined;
  const targetError = changesCurrency && !toValue ? tr("Escribe cuánto llegó.") : undefined;
  const noTarget = isTransfer && !target;
  const splitting = hasCategory && splits.length > 0;
  const splitAmounts = splits.map((p) => parseAmount(p.amount));
  const remaining = (value ?? 0) - splitAmounts.reduce<number>((a, m) => a + (m ?? 0), 0);
  const splitsError = splitting ? splitProblem(splitAmounts, remaining) : undefined;
  const closingNotice = noticeFor(date, account, isTransfer ? target : undefined);
  const { ofKind, quick } = categoryChoices(categories, kind, category, suggestions?.categories);

  function onDescribe(text: string) {
    setDescription(text);
    const previous = suggestions?.descriptions.find((d) => d.description === text && d.kind === kind);
    if (!previous || tx) return;
    if (!category && previous.category_id) setCategory(previous.category_id);
    if (!chosenAccount) setAccount(previous.account_id);
  }

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (amountError) return amountRef.current?.focus();
    if (targetError || noTarget || splitsError || cardProblems.installments || cardProblems.rate || !account) return;
    const sign = refund && hasCategory ? -1 : 1;
    const cardDetail = detailFor(cardUse, card, tx?.card);
    const input: TransactionInput = {
      id: tx?.id ?? draftId,
      date,
      kind,
      account_id: account.id,
      to_account_id: isTransfer ? (target?.id ?? null) : null,
      amount: value! * sign,
      to_amount: changesCurrency ? toValue : null,
      category_id: (hasCategory && !splitting && category) || null,
      ...(splitting && { splits: splits.map((p, i): Split => ({ category_id: p.category || null, amount: splitAmounts[i]! * sign })) }),
      ...(isTransfer && toDate && toDate !== date && { to_date: toDate }),
      description: description.trim(),
      note: note.trim(),
      tags: tags.split(",").map((t) => t.trim()).filter(Boolean),
      charges_gmf: gmf,
      ...(cardDetail && { card: cardDetail }),
    };
    // Beside the page, what changes in it may take this form away first, and `mutate` would not say anything.
    void save.mutateAsync(input).then((m) => {
      // A correction of the Banker is saved in the transaction it corrects.
      void changeFiles(m === "queued" ? input.id : m.id, added, removed);
      onDone();
      const undone = () => notify(tr("{name} sin guardar", { name: KIND_NAME[kind] }));
      if (m === "queued") notify(tr("Guardado en este dispositivo"), tx ? undefined : () => takeBack(input).then(undone));
      else notify(SAVED[kind], tx && !proposal ? undefined : () => deletion.mutateAsync(m).then(undone));
    }, () => {}); // The form shows its own error.
  }

  function remove() {
    if (waiting) {
      void discard(tx!.id).then(() => {
        onDone();
        notify(tr("Movimiento descartado"));
      }, notifyError);
      return;
    }
    deletion.mutate(tx!, {
      onSuccess() {
        onDone();
        notify(tr("Movimiento eliminado"), () => undo.mutateAsync([tx!.id]).then(() => notify(tr("Movimiento recuperado"))));
      },
      onError: notifyError,
    });
  }

  return {
    missing: isSuccess && !account,
    categories, suggestions, arrival, signed, kind, setKind,
    refund, setRefund, amount, setAmount, splits, setSplits,
    toDate, setToDate, toAmount, setToAmount, setAccount, setTarget,
    category, setCategory, description, date, setDate, note,
    setNote, tags, setTags, setGmf, card, setCard,
    submitted, added, setAdded, removed, setRemoved, reading,
    setReading, files, waiting, save, deletion, accounts,
    account, others, target, isTransfer, hasCategory, changesCurrency,
    official, paysGmf, gmf, cardUse, cardId, cardProblems,
    value, toValue, suggested, amountError, targetError, noTarget,
    splitting, remaining, splitsError, closingNotice, ofKind, quick,
    onDescribe, submit, remove, amountRef, tx,
  };
}

export type RecordForm = ReturnType<typeof useRecordForm>;
