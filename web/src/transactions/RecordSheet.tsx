import type { NewFile } from "../infrastructure/storage/db.ts";
import { asView, changeFiles, holdFiles, useQueuedFiles } from "../infrastructure/offline/files.ts";
import { Attachments } from "./Files.tsx";
import { createContext, useContext, useMemo, useRef, useState, type FormEvent, type ReactNode } from "react";
import { messageOf } from "../shared/lib/errors.ts";
import { request } from "../infrastructure/http/client.ts";
import { applyBatch, restore } from "../features/transactions/services/transactions.ts";
import { useAccounts } from "../features/accounts/facades/accounts.ts";
import { useRates } from "../features/investments/facades/rates.ts";
import { useSuggestions } from "../features/transactions/facades/transactions.ts";
import { useCategories } from "../features/categories/facades/categories.ts";
import { useWrite } from "../infrastructure/query/write.ts";
import type { TransactionInput } from "../api/types/TransactionInput";
import type { Transaction } from "../api/types/Transaction";
import type { Split } from "../api/types/Split";
import type { TransactionKind } from "../api/types/TransactionKind";
import { notify, notifyError } from "../shared/lib/toasts.ts";
import { CURRENCY_NAME, format, parseAmount, toInput } from "../shared/lib/money.ts";
import { shortDate, today } from "../shared/lib/dates.ts";
import { Sheet } from "../shared/ui/layouts/Sheet.tsx";
import { newId } from "../shared/lib/id.ts";
import { Field } from "../shared/ui/blocks/Field.tsx";
import { AmountInput } from "../shared/ui/blocks/AmountInput.tsx";
import { CategoryOptions } from "../shared/ui/blocks/CategoryOptions.tsx";
import { softOf } from "../features/categories/model/categories.ts";
import { Link } from "../shared/ui/elements/Link.tsx";
import { CardExtras, Installments } from "./CardFields.tsx";
import { cardErrors, detailFor, draftOf, type CardUse } from "./card.ts";
import { fromPesos, toPesos } from "../shared/lib/decimal.ts";
import { discard, record, rewrite, takeBack } from "../infrastructure/offline/outbox.ts";
import { KIND_NAME } from "./model.ts";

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

const RecordContext = createContext<(m?: Transaction, draft?: Draft, proposal?: boolean) => void>(() => {});
/**
 * Opens the form. With a transaction it edits it; without one it records a new one, with or without a draft.
 * If it is a proposal of the assistant, saving it confirms it.
 */
export const useRecord = () => useContext(RecordContext);

export function RecordProvider({ children }: { children: ReactNode }) {
  const [open, setOpen] = useState(false);
  const [current, setCurrent] = useState<{ key: string; tx?: Transaction; draft?: Draft; proposal?: boolean }>({ key: "" });
  const amount = useRef<HTMLInputElement>(null);
  const openSheet = useMemo(
    () => (tx?: Transaction, draft?: Draft, proposal = false) => {
      setCurrent({ key: newId(), proposal, ...(tx && { tx }), ...(draft && { draft }) });
      setOpen(true);
    },
    [],
  );
  return (
    <RecordContext value={openSheet}>
      {children}
      <Sheet
        title={current.proposal ? "Revisar propuesta" : current.tx ? `Editar ${KIND_NAME[current.tx.kind].toLowerCase()}` : "Registrar"}
        open={open}
        onClose={() => setOpen(false)}
        focusRef={amount}
      >
        {!current.tx && !current.draft && (
          <Link className="to-banker" href="/banker" onClick={() => setOpen(false)}>
            Contárselo al Banker con voz, foto o texto
          </Link>
        )}
        <EditForm key={current.key} draftId={current.key} proposal={current.proposal ?? false} tx={current.tx} draft={current.draft} amountRef={amount} onDone={() => setOpen(false)} />
      </Sheet>
    </RecordContext>
  );
}

const KINDS = ["expense", "income", "transfer"] as const;
const SAVED: Record<TransactionKind, string> = {
  expense: "Gasto guardado",
  income: "Ingreso guardado",
  transfer: "Transferencia guardada",
  adjustment: "Ajuste guardado",
  opening: "Saldo inicial guardado",
};

function EditForm({
  tx,
  draft,
  draftId,
  proposal,
  amountRef,
  onDone,
}: {
  tx: Transaction | undefined;
  draft: Draft | undefined;
  draftId: string;
  proposal: boolean;
  amountRef: React.RefObject<HTMLInputElement | null>;
  onDone: () => void;
}) {
  const { data: allAccounts = [], isSuccess } = useAccounts();
  const { data: categories = [] } = useCategories();
  const { data: suggestions } = useSuggestions();

  const mainEntries = tx?.entries.filter((p) => p.role === "main") ?? [];
  const [source, second] = mainEntries;
  const arrival = tx?.kind === "transfer" ? second : undefined;
  const divided = !arrival && mainEntries.length > 1;
  const signed = tx?.kind === "adjustment" || tx?.kind === "opening";
  const [kind, setKind] = useState<TransactionKind>(tx?.kind ?? draft?.kind ?? "expense");
  // The sign that subtracts from an expense or an income means it is a refund.
  const ownSign = tx?.kind === "expense" ? -1 : 1;
  const total = mainEntries.reduce((a, p) => a + p.amount, 0) * ownSign;
  const initial = arrival ? Math.abs(source!.amount) : signed ? total : Math.abs(total);
  const [refund, setRefund] = useState(!arrival && !signed && total < 0);
  const [amount, setAmount] = useState(tx ? toInput(initial) : draft ? toInput(draft.amount) : "");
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
  const [chosenGmf, setGmf] = useState(tx ? tx.entries.some((p) => p.role === "gmf") : undefined);
  const [card, setCard] = useState(() => draftOf(tx?.card));
  const [submitted, setSubmitted] = useState(false);
  const toSend = useQueuedFiles(tx?.id);
  const [added, setAdded] = useState<NewFile[]>([]);
  const [removed, setRemoved] = useState<string[]>([]);
  const [reading, setReading] = useState(false);
  // One that arrives while the form is open is in both places for a moment.
  const files = [
    ...(tx?.files ?? []),
    ...[...toSend, ...added].map((f) => ({ ...asView(f), blob: f.blob })),
  ].filter((f, i, all) => !removed.includes(f.id) && all.findIndex((o) => o.id === f.id) === i);

  // Version zero: it is still waiting on this device.
  const waiting = tx?.version === 0 && !proposal;
  const save = useWrite(async (d: TransactionInput): Promise<Transaction | "queued"> => {
    if (tx && !proposal && !waiting) return request<Transaction>("PUT", `/transactions/${tx.id}`, { ...d, version: tx.version });
    // At the same time: neither waits for the other if the page closes on the way.
    const [saved] = await Promise.all([
      proposal ? request<Transaction>("POST", `/proposals/${d.id}/confirm`, d) : waiting ? rewrite(d) : record(d),
      holdFiles(d.id, added),
    ]);
    return saved;
  });
  const deletion = useWrite((m: Transaction) => applyBatch([m], { action: "delete" }));
  const undo = useWrite(restore);

  const accounts = allAccounts.filter((c) => (!c.archived && (kind === "transfer" || c.kind !== "loan")) || mainEntries.some((p) => p.account_id === c.id));
  const account =
    accounts.find((c) => c.id === (chosenAccount ?? suggestions?.account_id) && (chosenAccount || c.id !== chosenTarget)) ??
    accounts.find((c) => c.id !== chosenTarget) ??
    accounts[0];
  if (isSuccess && !account) {
    return (
      <div className="empty">
        <p>Para registrar un movimiento necesitas una cuenta.</p>
        <Link className="button strong" href="/cuentas" onClick={onDone}>
          Ir a cuentas
        </Link>
      </div>
    );
  }
  const others = accounts.filter((c) => c.id !== account?.id);
  const target = others.find((c) => c.id === chosenTarget) ?? others[0];
  const isTransfer = kind === "transfer";
  const hasCategory = kind === "expense" || kind === "income";
  const changesCurrency = isTransfer && target && account && target.currency !== account.currency;
  // With pesos on one side, the official rate suggests the other. What really arrived is typed.
  const { data: rates } = useRates(date, Boolean(changesCurrency));
  const foreign = account?.currency === "COP" ? target?.currency : account?.currency;
  const official = changesCurrency && [account.currency, target.currency].includes("COP") ? rates?.find((r) => r.currency === foreign) : undefined;
  const paysGmf = (kind === "expense" || isTransfer) && account?.currency === "COP" && (account.kind !== "card" || account.charges_gmf);
  const gmf = paysGmf && !refund && (chosenGmf ?? account.charges_gmf);

  // Income on a card is money it gives back; adjustments keep what they already were.
  const cardUse: CardUse =
    isTransfer && target?.kind === "card" ? "payment"
    : account?.kind !== "card" ? null
    : isTransfer ? "withdrawal"
    : kind === "income" ? (tx?.card?.nature === "payment" ? "payment" : "refund")
    : kind === "expense" ? (refund ? "refund" : "expense")
    : null;
  const cardId = cardUse === "payment" && isTransfer ? target?.id : account?.id;
  const cardProblems = cardErrors(cardUse, card);

  const value = parseAmount(amount);
  const toValue = parseAmount(toAmount);
  const suggested = official && value ? (account?.currency === "COP" ? fromPesos(value, official.rate) : toPesos(value, official.rate)) : 0;
  const amountError = value === null || (!value && kind !== "opening") ? "Escribe el monto." : undefined;
  const targetError = changesCurrency && !toValue ? "Escribe cuánto llegó." : undefined;
  const noTarget = isTransfer && !target;
  const splitting = hasCategory && splits.length > 0;
  const splitAmounts = splits.map((p) => parseAmount(p.amount));
  const remaining = (value ?? 0) - splitAmounts.reduce<number>((a, m) => a + (m ?? 0), 0);
  const splitsError = !splitting ? undefined : splitAmounts.some((m) => !m) ? "Escribe el monto de cada parte." : remaining ? "Las partes deben sumar el monto total." : undefined;
  const closedAccounts = [account, isTransfer ? target : undefined].filter((c) => c?.closed_until && date <= c.closed_until);
  const closingNotice = closedAccounts.length
    ? `${closedAccounts.map((c) => c!.name).join(" y ")}: cuadrada hasta el ${shortDate(closedAccounts[0]!.closed_until!)}. Guardar aquí puede cambiar ese saldo.`
    : undefined;

  const ofKind = categories.filter((c) => c.kind === kind && !c.archived && !c.system);
  const used = (suggestions?.categories ?? []).filter((id) => ofKind.some((c) => c.id === id));
  const parents = new Set(ofKind.map((c) => c.parent_id));
  const quick = [...new Set([...used, ...ofKind.filter((c) => !parents.has(c.id)).map((c) => c.id)])].slice(0, 6);
  if (category && !quick.includes(category) && ofKind.some((c) => c.id === category)) quick[5] = category;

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
    save.mutate(input, {
      onSuccess(m) {
        // A correction of the Banker is saved in the transaction it corrects.
        void changeFiles(m === "queued" ? input.id : m.id, added, removed);
        onDone();
        const undone = () => notify(`${KIND_NAME[kind]} sin guardar`);
        if (m === "queued") notify("Guardado en este dispositivo", tx ? undefined : () => takeBack(input).then(undone));
        else notify(SAVED[kind], tx && !proposal ? undefined : () => deletion.mutateAsync(m).then(undone));
      },
    });
  }

  function remove() {
    if (waiting) {
      void discard(tx!.id).then(() => {
        onDone();
        notify("Movimiento descartado");
      }, notifyError);
      return;
    }
    deletion.mutate(tx!, {
      onSuccess() {
        onDone();
        notify("Movimiento eliminado", () => undo.mutateAsync([tx!.id]).then(() => notify("Movimiento recuperado")));
      },
      onError: notifyError,
    });
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      {tx?.assistant && <p className="muted">Lo propuso el Banker y tú lo confirmaste.</p>}
      {!signed && (
        <fieldset className="segment">
          <legend className="sr-only">Tipo de movimiento</legend>
          {KINDS.map((t) => (
            <label key={t}>
              <input
                type="radio"
                name="kind"
                checked={kind === t}
                onChange={() => {
                  setKind(t);
                  setCategory("");
                  setSplits([]);
                  setRefund(false);
                }}
              />
              <span>{KIND_NAME[t]}</span>
            </label>
          ))}
        </fieldset>
      )}

      <Field
        className="large"
        label={changesCurrency ? `Sale en ${CURRENCY_NAME[account.currency].toLowerCase()}` : `Monto en ${CURRENCY_NAME[account?.currency ?? "COP"].toLowerCase()}`}
        error={submitted ? amountError : undefined}
      >
        {(a) => <AmountEntry {...a} value={amount} onChange={setAmount} signed={signed} inputRef={amountRef} placeholder="0" />}
      </Field>

      {splitting && <Splits splits={splits} onChange={setSplits} remaining={remaining} error={submitted ? splitsError : undefined} options={<CategoryOptions categories={categories.filter((c) => !c.system)} kind={kind as "expense"} />} />}
      {hasCategory && !splitting && (
        <div className="field">
          <div className="chips" role="group" aria-label="Categorías frecuentes">
            {quick.map((id) => (
              <button
                key={id}
                type="button"
                className="chip"
                style={softOf(id, categories)}
                aria-pressed={category === id}
                onClick={() => setCategory(category === id ? "" : id)}
              >
                {ofKind.find((c) => c.id === id)?.name}
              </button>
            ))}
          </div>
          <select aria-label="Categoría" value={category} onChange={(e) => setCategory(e.target.value)}>
            <option value="">Sin categoría</option>
            <CategoryOptions categories={categories.filter((c) => !c.system)} kind={kind} />
          </select>
        </div>
      )}

      <div className="pair">
        <Field label={isTransfer ? "Desde" : "Cuenta"}>
          {(a) => (
            <select {...a} value={account?.id} disabled={kind === "opening"} onChange={(e) => setAccount(e.target.value)}>
              {accounts.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.name}
                </option>
              ))}
            </select>
          )}
        </Field>
        {isTransfer ? (
          <Field label="Hacia" error={noTarget ? "Necesitas otra cuenta para transferir." : undefined}>
            {(a) => (
              <select {...a} value={target?.id} disabled={!target} onChange={(e) => setTarget(e.target.value)}>
                {others.map((c) => (
                  <option key={c.id} value={c.id}>
                    {c.name}
                  </option>
                ))}
              </select>
            )}
          </Field>
        ) : (
          <DateField value={date} onChange={setDate} notice={closingNotice} />
        )}
      </div>

      {changesCurrency && (
        <Field
          label={`Llega en ${CURRENCY_NAME[target.currency].toLowerCase()}`}
          error={submitted ? targetError : undefined}
          help={value && toValue ? `Tasa: ${rate(value, account.currency, toValue, target.currency)}` : undefined}
        >
          {(a) => <AmountInput {...a} value={toAmount} onChange={setToAmount} placeholder="0" />}
        </Field>
      )}
      {changesCurrency && official && suggested > 0 && suggested !== toValue && (
        <button type="button" className="button wrap" onClick={() => setToAmount(toInput(suggested))}>
          Usar la tasa del {shortDate(official.date)}: {format(suggested, target.currency)}
        </button>
      )}
      {isTransfer && <DateField value={date} onChange={setDate} notice={closingNotice} />}

      <Installments use={cardUse} draft={card} onChange={setCard} errors={submitted ? cardProblems : {}} />

      {paysGmf && !refund && (
        <label className="check">
          <input type="checkbox" checked={gmf} onChange={(e) => setGmf(e.target.checked)} />
          Sumar el 4x1000
        </label>
      )}

      <Field label="Descripción">
        {(a) => (
          <input {...a} value={description} maxLength={200} list="descriptions" autoComplete="off" enterKeyHint="done" onChange={(e) => onDescribe(e.target.value)} />
        )}
      </Field>
      <datalist id="descriptions">
        {suggestions?.descriptions.filter((d) => d.kind === kind).slice(0, 60).map((d) => <option key={d.description} value={d.description} />)}
      </datalist>

      <Attachments
        files={files}
        reading={reading}
        onReading={setReading}
        onAdd={(more) => setAdded([...added, ...more])}
        onRemove={(id) => (added.some((f) => f.id === id) ? setAdded(added.filter((f) => f.id !== id)) : setRemoved([...removed, id]))}
      />

      <details open={Boolean(tx?.note || tx?.tags.length || arrival?.date || refund || tx?.card?.target_id || tx?.card?.annual_rate || (submitted && cardProblems.rate))}>
        <summary>Más detalles</summary>
        {hasCategory && !splitting && (
          <button
            type="button"
            className="button"
            onClick={() => setSplits([{ key: newId(), category, amount }, { key: newId(), category: "", amount: "" }])}
          >
            Dividir entre categorías
          </button>
        )}
        {(kind === "expense" || refund) && (
          <label className="check">
            <input type="checkbox" checked={refund} onChange={(e) => setRefund(e.target.checked)} />
            Es una devolución
          </label>
        )}
        {cardUse && cardId && <CardExtras use={cardUse} cardId={cardId} draft={card} onChange={setCard} errors={submitted ? cardProblems : {}} />}
        {isTransfer && (
          <Field label="Llega otro día" help="Déjalo vacío si llega el mismo día.">
            {(a) => <input {...a} type="date" min={date} max="2100-12-31" value={toDate} onChange={(e) => setToDate(e.target.value)} />}
          </Field>
        )}
        <Field label="Nota">
          {(a) => <textarea {...a} rows={2} maxLength={2000} value={note} onChange={(e) => setNote(e.target.value)} />}
        </Field>
        <Field label="Etiquetas" help="Sepáralas con comas.">
          {(a) => <input {...a} value={tags} autoComplete="off" onChange={(e) => setTags(e.target.value)} />}
        </Field>
      </details>

      <footer className="sheet-foot">
        {save.isError && (
          <p className="error" role="alert">
            {messageOf(save.error)}
          </p>
        )}
        <button className="button strong" disabled={save.isPending || reading}>
          {save.isPending ? "Guardando…" : `${proposal ? "Confirmar" : "Guardar"} ${KIND_NAME[kind].toLowerCase()}`}
        </button>
        {tx && !proposal && tx.kind !== "opening" && (
          <button type="button" className="button danger" disabled={deletion.isPending} onClick={remove}>
            {waiting ? "Descartar" : "Eliminar"}
          </button>
        )}
      </footer>
    </form>
  );
}

/** The main amount needs an outside reference to receive focus on opening. */
function AmountEntry({ inputRef, ...p }: React.ComponentProps<typeof AmountInput> & { inputRef: React.RefObject<HTMLInputElement | null> }) {
  return (
    <span
      className="amount-box"
      ref={(n) => {
        inputRef.current = n?.querySelector("input") ?? null;
      }}
    >
      <AmountInput {...p} />
    </span>
  );
}

interface EditableSplit {
  key: string;
  category: string;
  amount: string;
}

function Splits({ splits, onChange, remaining, error, options }: {
  splits: EditableSplit[];
  onChange: (p: EditableSplit[]) => void;
  remaining: number;
  error: string | undefined;
  options: ReactNode;
}) {
  const update = (i: number, c: Partial<EditableSplit>) => onChange(splits.map((p, j) => (i === j ? { ...p, ...c } : p)));
  // With a single part there is no split anymore.
  const remove = (i: number) => onChange(splits.length > 2 ? splits.filter((_, j) => j !== i) : []);
  return (
    <fieldset className="splits">
      <legend>Partes</legend>
      {splits.map((p, i) => (
        <div key={p.key} className="split">
          <select aria-label={`Categoría de la parte ${i + 1}`} value={p.category} onChange={(e) => update(i, { category: e.target.value })}>
            <option value="">Sin categoría</option>
            {options}
          </select>
          <AmountInput aria-label={`Monto de la parte ${i + 1}`} value={p.amount} onChange={(amount) => update(i, { amount })} signed placeholder="0" />
          <button type="button" className="button quiet" aria-label={`Quitar la parte ${i + 1}`} onClick={() => remove(i)}>
            Quitar
          </button>
        </div>
      ))}
      <p className={error ? "error" : "help"} role="status">
        {error ?? (remaining ? `${remaining > 0 ? "Faltan" : "Sobran"} ${format(Math.abs(remaining))} por repartir.` : "Las partes suman el total.")}
      </p>
      <button type="button" className="button" onClick={() => onChange([...splits, { key: newId(), category: "", amount: remaining > 0 ? toInput(remaining) : "" }])}>
        Agregar parte
      </button>
    </fieldset>
  );
}

function DateField({ value, onChange, notice }: { value: string; onChange: (v: string) => void; notice: string | undefined }) {
  return (
    <Field label="Fecha" help={notice}>
      {(a) => <input {...a} type="date" required min="1990-01-01" max="2100-12-31" value={value} onChange={(e) => e.target.value && onChange(e.target.value)} />}
    </Field>
  );
}

/** Informative rate: it is not saved nor used in any calculation. */
function rate(sent: number, sentCurrency: "COP" | "USD" | "EUR", received: number, receivedCurrency: "COP" | "USD" | "EUR") {
  const [pesos, foreign, m] = sentCurrency === "COP" ? [sent, received, receivedCurrency] : [received, sent, sentCurrency];
  const local = sentCurrency === "COP" ? sentCurrency : receivedCurrency;
  return `${format(Math.round((pesos / foreign) * 100), local)} por ${m}`;
}
