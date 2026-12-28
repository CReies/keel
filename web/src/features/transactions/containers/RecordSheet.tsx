import { Day } from "../../../shared/ui/elements/Day.tsx";
import { Attachments } from "../ui/Files.tsx";
import { createContext, useContext, type ReactNode } from "react";
import { messageOf } from "../../../shared/lib/errors.ts";
import type { Transaction } from "../../../api/types/Transaction";
import { format, toInput } from "../../../shared/lib/money.ts";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { newId } from "../../../shared/lib/id.ts";
import { usePath } from "../../../shared/lib/route.ts";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { AmountInput } from "../../../shared/ui/blocks/AmountInput.tsx";
import { CategoryOptions } from "../../../shared/ui/blocks/CategoryOptions.tsx";
import { softOf } from "../../categories/model/categories.ts";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { useBankerName } from "../../companion/facades/company.ts";
import { CardExtras, Installments } from "./CardFields.tsx";
import { KIND_NAME } from "../model/transactions.ts";
import { rate } from "../model/rate.ts";
import { AmountEntry, Splits, DateField } from "../ui/RecordFields.tsx";
import { useRecordForm, type FormProps, type RecordForm, type Draft } from "./useRecordForm.ts";
import { RecordingContext, useRecording, type Recorded, type Recording } from "./useRecording.ts";
import { currencyName } from "../../../shared/lib/currencies.ts";
import { mainCurrency, taxName } from "../../../shared/lib/region.ts";

const RecordContext = createContext<(m?: Transaction, draft?: Draft, proposal?: boolean) => void>(() => {});
/**
 * Opens the form. With a transaction it edits it; without one it records a new one, with or without a draft.
 * If it is a proposal of the assistant, saving it confirms it.
 */
export const useRecord = () => useContext(RecordContext);

export function RecordProvider({ children }: { children: ReactNode }) {
  const r = useRecording();
  return (
    <RecordContext value={r.record}>
      <RecordingContext value={r}>
        {children}
        {!r.docked && (
          <Sheet title={titleOf(r.shown)} open={r.open} onClose={r.close} focusRef={r.amount}>
            <RecordBody recording={r} />
          </Sheet>
        )}
      </RecordingContext>
    </RecordContext>
  );
}

export function titleOf({ tx, proposal }: Recorded) {
  if (proposal) return "Revisar propuesta";
  return tx ? `Editar ${KIND_NAME[tx.kind].toLowerCase()}` : "Registrar";
}

/** The same over the page and beside it. */
export function RecordBody({ recording: r }: { recording: Recording }) {
  const { key, tx, draft, proposal = false } = r.shown;
  const { to } = useBankerName();
  const withBanker = usePath() === "/banker";
  return (
    <>
      {!tx && !draft && !withBanker && (
        <Link className="to-banker" href="/banker" onClick={() => !r.docked && r.close()}>
          Contárselo {to} con voz, foto o texto
        </Link>
      )}
      <EditForm key={key} draftId={key} proposal={proposal} tx={tx} draft={draft} amountRef={r.amount} onDirty={r.setDirty} onDone={r.finish} />
    </>
  );
}

function EditForm(props: FormProps) {
  const form = useRecordForm(props);
  const { tx, proposal, onDone } = props;
  if (form.missing) {
    return (
      <div className="empty">
        <p>Para registrar un movimiento necesitas una cuenta.</p>
        <Link className="button strong" href="/cuentas" onClick={onDone}>
          Ir a cuentas
        </Link>
      </div>
    );
  }
  const {
    suggestions, kind, refund, description, setGmf, card,
    setCard, submitted, added, setAdded, removed, setRemoved,
    reading, setReading, files, waiting, save, deletion,
    paysGmf, gmf, cardUse, cardProblems,
    onDescribe, submit, remove,
  } = form;
  return (
    <form className="form" onSubmit={submit} noValidate>
      {tx?.assistant && <p className="muted">Lo propuso el Banker y tú lo confirmaste.</p>}
      <AmountFields form={form} />

      <AccountFields form={form} />

      <Installments use={cardUse} draft={card} onChange={setCard} errors={submitted ? cardProblems : {}} />

      {paysGmf && !refund && (
        <label className="check">
          <input type="checkbox" checked={gmf} onChange={(e) => setGmf(e.target.checked)} />
          Sumar el {taxName()}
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

      <MoreDetails form={form} />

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

const KINDS = ["expense", "income", "transfer"] as const;

function AmountFields({ form }: { form: RecordForm }) {
  const {
    categories, signed, kind, setKind, setRefund, amount,
    setAmount, splits, setSplits, category, setCategory, submitted,
    account, changesCurrency, amountError,
    splitting, remaining, splitsError, ofKind, quick, amountRef,
  } = form;
  const currency = account?.currency ?? mainCurrency();
  return (
    <>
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
        label={changesCurrency && account ? `Sale en ${currencyName(account.currency)}` : `Monto en ${currencyName(currency)}`}
        error={submitted ? amountError : undefined}
      >
        {(a) => <AmountEntry {...a} currency={currency} value={amount} onChange={setAmount} signed={signed} inputRef={amountRef} placeholder="0" />}
      </Field>

      {(kind === "expense" || kind === "income") && splitting && <Splits currency={currency} splits={splits} onChange={setSplits} remaining={remaining} error={submitted ? splitsError : undefined} options={<CategoryOptions categories={categories.filter((c) => !c.system)} kind={kind} />} />}
      {(kind === "expense" || kind === "income") && !splitting && (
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
    </>
  );
}

function AccountFields({ form }: { form: RecordForm }) {
  const {
    kind, toAmount, setToAmount, setAccount, setTarget, date,
    setDate, submitted, accounts, account, others, target,
    isTransfer, changesCurrency, official, value, toValue, suggested,
    targetError, noTarget, closingNotice,
  } = form;
  return (
    <>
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

      {changesCurrency && account && target && (
        <Field
          label={`Llega en ${currencyName(target.currency)}`}
          error={submitted ? targetError : undefined}
          help={value && toValue ? `Tasa: ${rate(value, account.currency, toValue, target.currency)}` : undefined}
        >
          {(a) => <AmountInput {...a} currency={target.currency} value={toAmount} onChange={setToAmount} placeholder="0" />}
        </Field>
      )}
      {changesCurrency && target && official && suggested > 0 && suggested !== toValue && (
        <button type="button" className="button wrap" onClick={() => setToAmount(toInput(suggested))}>
          Usar la tasa del <Day date={official.date} />: {format(suggested, target.currency)}
        </button>
      )}
      {isTransfer && <DateField value={date} onChange={setDate} notice={closingNotice} />}
    </>
  );
}

function MoreDetails({ form }: { form: RecordForm }) {
  const {
    arrival, kind, refund, setRefund, amount, setSplits,
    toDate, setToDate, category, date, note, setNote,
    tags, setTags, card, setCard, submitted,
    isTransfer, hasCategory, cardUse, cardId, cardProblems,
    splitting, tx,
  } = form;
  return (
    <>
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
    </>
  );
}
