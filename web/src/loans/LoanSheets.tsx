import { useState, type FormEvent } from "react";
import { ApiError } from "../shared/lib/errors.ts";
import { request } from "../infrastructure/http/client.ts";
import { useAccounts } from "../features/accounts/facades/accounts.ts";
import { useWrite } from "../infrastructure/query/write.ts";
import type { Currency } from "../api/types/Currency";
import type { Loan } from "../api/types/Loan";
import type { LoanDirection } from "../api/types/LoanDirection";
import type { LoanEdit } from "../api/types/LoanEdit";
import type { LoanMovement } from "../api/types/LoanMovement";
import type { LoanPaymentInput } from "../api/types/LoanPaymentInput";
import type { NewLoan } from "../api/types/NewLoan";
import { PastDate } from "../shared/ui/blocks/PastDate.tsx";
import { SheetFoot } from "../shared/ui/blocks/SheetFoot.tsx";
import { formatDecimal, isPercent } from "../shared/lib/decimal.ts";
import { today } from "../shared/lib/dates.ts";
import { newId } from "../shared/lib/id.ts";
import { CURRENCY_NAME, format, parseAmount, toInput } from "../shared/lib/money.ts";
import { navigate } from "../shared/lib/route.ts";
import { Sheet } from "../shared/ui/layouts/Sheet.tsx";
import { notify } from "../shared/lib/toasts.ts";
import { AmountInput } from "../shared/ui/blocks/AmountInput.tsx";
import { Field } from "../shared/ui/blocks/Field.tsx";
import { MoneyFields, useMoney } from "./MoneyFields.tsx";
import { DIRECTION_NAME, loanPath } from "./model.ts";

type SheetProps = { open: boolean; onClose: () => void };
const isDuplicate = (e: unknown) => e instanceof ApiError && e.code === "loan_money_recorded";

export function NewLoanSheet(p: SheetProps) {
  return (
    <Sheet title="Agregar préstamo" {...p}>
      <NewLoanForm onClose={p.onClose} />
    </Sheet>
  );
}

function NewLoanForm({ onClose }: { onClose: () => void }) {
  const { data: accounts = [] } = useAccounts();
  const [id] = useState(newId);
  const [direction, setDirection] = useState<LoanDirection>("borrowed");
  const [name, setName] = useState("");
  const [currency, setCurrency] = useState<Currency>("COP");
  const [amount, setAmount] = useState("");
  const [date, setDate] = useState(today);
  const [terms, setTerms] = useState({ annual: "", due: "" });
  const [submitted, setSubmitted] = useState(false);
  const money = useMoney(currency);
  const save = useWrite((d: NewLoan) => request<Loan>("POST", "/loans", d));
  const borrowed = direction === "borrowed";
  const value = parseAmount(amount);
  const known = money.draft.place === "none";
  const currencies = (Object.keys(CURRENCY_NAME) as Currency[]).filter((c) => c === "COP" || accounts.some((a) => a.currency === c && !a.archived));
  const errors = {
    name: name.trim() ? undefined : borrowed ? "Escribe a quién le debes." : "Escribe quién te debe.",
    amount: money.existing || value ? undefined : "Escribe cuánto.",
    annual: !terms.annual || isPercent(terms.annual) ? undefined : "Escribe la tasa, como 9,5.",
    movement: money.incomplete ? "Elige el movimiento." : undefined,
  };
  const shown = (e: string | undefined) => (submitted ? e : undefined);

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (Object.values(errors).some(Boolean)) return;
    save.mutate(
      { id, name: name.trim(), direction, currency, amount: value ?? 0, date, annual: terms.annual.trim() || null, due: terms.due || null, money: money.money },
      {
        onSuccess() {
          onClose();
          notify("Préstamo guardado");
          navigate(loanPath(id));
        },
      },
    );
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <fieldset className="segment">
        <legend className="sr-only">Quién debe</legend>
        {(["borrowed", "lent"] as const).map((d) => (
          <label key={d}>
            <input
              type="radio"
              name="direction"
              checked={direction === d}
              onChange={() => {
                setDirection(d);
                money.setDraft({ ...money.draft, movement: undefined });
              }}
            />
            <span>{DIRECTION_NAME[d]}</span>
          </label>
        ))}
      </fieldset>
      <Field label={borrowed ? "A quién" : "Quién"} error={shown(errors.name)}>
        {(a) => <input {...a} value={name} maxLength={60} autoComplete="off" onChange={(e) => setName(e.target.value)} />}
      </Field>
      {currencies.length > 1 && (
        <Field label="Moneda">
          {(a) => (
            <select {...a} value={currency} onChange={(e) => setCurrency(e.target.value as Currency)}>
              {currencies.map((c) => (
                <option key={c} value={c}>
                  {CURRENCY_NAME[c]}
                </option>
              ))}
            </select>
          )}
        </Field>
      )}
      <MoneyFields
        money={money}
        label={borrowed ? "El dinero llegó a" : "El dinero salió de"}
        currency={currency}
        kind={borrowed ? "income" : "expense"}
        none="Es de antes: anotar solo lo que falta"
        error={shown(errors.movement)}
        duplicated={isDuplicate(save.error)}
      />
      {!money.existing && (
        <div className="pair">
          <Field label={known ? "Falta por pagar" : "Monto"} error={shown(errors.amount)}>
            {(a) => <AmountInput {...a} value={amount} onChange={setAmount} placeholder="0" />}
          </Field>
          <PastDate label={known ? "A la fecha" : "Fecha"} value={date} onChange={setDate} />
        </div>
      )}
      <TermFields terms={terms} onChange={setTerms} error={shown(errors.annual)} />
      <SheetFoot error={save.error} pending={save.isPending} label="Guardar préstamo" />
    </form>
  );
}

type Terms = { annual: string; due: string };

const TermFields = ({ terms, onChange, error }: { terms: Terms; onChange: (t: Terms) => void; error: string | undefined }) => (
  <div className="pair">
    <Field label="Tasa E.A. % (opcional)" error={error}>
      {(a) => <input {...a} value={terms.annual} inputMode="decimal" autoComplete="off" onChange={(e) => onChange({ ...terms, annual: e.target.value })} />}
    </Field>
    <Field label="Se termina de pagar (opcional)">
      {(a) => <input {...a} type="date" min="1990-01-01" max="2100-12-31" value={terms.due} onChange={(e) => onChange({ ...terms, due: e.target.value })} />}
    </Field>
  </div>
);

export function EditLoanSheet({ loan, ...p }: { loan: Loan } & SheetProps) {
  return (
    <Sheet title="Editar préstamo" {...p}>
      <EditLoanForm loan={loan} onClose={p.onClose} />
    </Sheet>
  );
}

function EditLoanForm({ loan: l, onClose }: { loan: Loan; onClose: () => void }) {
  const [name, setName] = useState(l.name);
  const [terms, setTerms] = useState({ annual: l.annual ? formatDecimal(l.annual) : "", due: l.due ?? "" });
  const [submitted, setSubmitted] = useState(false);
  const save = useWrite((d: LoanEdit) => request<Loan>("PUT", `/loans/${l.id}`, d));
  const nameError = name.trim() ? undefined : "Escribe un nombre.";
  const rateError = !terms.annual || isPercent(terms.annual) ? undefined : "Escribe la tasa, como 9,5.";

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (nameError || rateError) return;
    save.mutate(
      { version: l.version, name: name.trim(), annual: terms.annual.trim() || null, due: terms.due || null, archived: l.archived },
      {
        onSuccess() {
          onClose();
          notify("Préstamo guardado");
        },
      },
    );
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <Field label="Nombre" error={submitted ? nameError : undefined}>
        {(a) => <input {...a} value={name} maxLength={60} autoComplete="off" onChange={(e) => setName(e.target.value)} />}
      </Field>
      <TermFields terms={terms} onChange={setTerms} error={submitted ? rateError : undefined} />
      <SheetFoot error={save.error} pending={save.isPending} label="Guardar préstamo" />
    </form>
  );
}

export function PaymentSheet({ loan, ...p }: { loan: Loan } & SheetProps) {
  return (
    <Sheet title="Registrar abono" {...p}>
      <PaymentForm loan={loan} onClose={p.onClose} />
    </Sheet>
  );
}

function PaymentForm({ loan: l, onClose }: { loan: Loan; onClose: () => void }) {
  const borrowed = l.direction === "borrowed";
  const [interestId] = useState(newId);
  const [amount, setAmount] = useState("");
  const [date, setDate] = useState(today);
  const [interest, setInterest] = useState("");
  const [submitted, setSubmitted] = useState(false);
  const money = useMoney(l.currency);
  const save = useWrite((d: LoanPaymentInput) => request<Loan>("POST", `/loans/${l.id}/payments`, d));
  const paid = money.draft.movement?.entries.find((e) => e.role === "main")?.amount;
  const value = money.existing ? (paid === undefined ? null : Math.abs(paid)) : parseAmount(amount);
  const cost = interest ? parseAmount(interest) : 0;
  const errors = {
    amount: money.existing || value ? undefined : "Escribe cuánto.",
    interest: cost === null ? "Ese monto no se puede leer." : undefined,
    movement: money.incomplete ? "Elige el movimiento." : undefined,
  };
  const shown = (e: string | undefined) => (submitted ? e : undefined);
  const left = value && cost !== null ? l.owed - value + cost : null;

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (Object.values(errors).some(Boolean) || !money.money) return;
    save.mutate(
      { money: money.money, amount: value ?? 0, date, interest: cost ?? 0, interest_id: interestId },
      {
        onSuccess() {
          onClose();
          notify("Abono registrado");
        },
      },
    );
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <MoneyFields
        money={money}
        label={borrowed ? "Pagaste desde" : "Te pagaron en"}
        currency={l.currency}
        kind={borrowed ? "expense" : "income"}
        error={shown(errors.movement)}
        duplicated={isDuplicate(save.error)}
      />
      {!money.existing && (
        <div className="pair">
          <Field label={borrowed ? "Pagaste en total" : "Te pagaron en total"} error={shown(errors.amount)}>
            {(a) => <AmountInput {...a} value={amount} onChange={setAmount} placeholder="0" />}
          </Field>
          <PastDate label="Fecha" value={date} onChange={setDate} />
        </div>
      )}
      <InterestField loan={l} value={interest} onChange={setInterest} error={shown(errors.interest)} />
      {left !== null && left >= 0 && <p className="muted">Después faltarán {format(left, l.currency)}.</p>}
      <SheetFoot error={save.error} pending={save.isPending} label="Registrar abono" />
    </form>
  );
}

function InterestField({ loan: l, value, onChange, error }: { loan: Loan; value: string; onChange: (v: string) => void; error: string | undefined }) {
  const suggested = l.suggested_interest;
  return (
    <>
      <Field
        label="De eso, intereses"
        error={error}
        help={l.direction === "borrowed" ? "Solo esta parte cuenta como gasto. El resto baja la deuda." : "Solo esta parte cuenta como ingreso. El resto baja lo que te deben."}
      >
        {(a) => <AmountInput {...a} value={value} onChange={onChange} placeholder="0" />}
      </Field>
      {Boolean(suggested) && !value && (
        <button type="button" className="button wrap" onClick={() => onChange(toInput(suggested!))}>
          Usar {format(suggested!, l.currency)}, según la tasa
        </button>
      )}
    </>
  );
}

/** Says how much of a payment already recorded was interest. */
export function InterestSheet({ loan, movement, ...p }: { loan: Loan; movement: LoanMovement } & SheetProps) {
  return (
    <Sheet title="Intereses del abono" {...p}>
      <InterestForm loan={loan} movement={movement} onClose={p.onClose} />
    </Sheet>
  );
}

function InterestForm({ loan: l, movement: m, onClose }: { loan: Loan; movement: LoanMovement; onClose: () => void }) {
  const [id] = useState(newId);
  const [text, setText] = useState(m.interest ? toInput(m.interest) : "");
  const value = text ? parseAmount(text) : 0;
  const save = useWrite((interest: number) => request<Loan>("PUT", `/loans/${l.id}/payments/${m.transaction_id}/interest`, { interest, interest_id: id }));

  function submit(e: FormEvent) {
    e.preventDefault();
    if (value === null) return;
    save.mutate(value, {
      onSuccess() {
        onClose();
        notify("Intereses guardados");
      },
    });
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <p className="muted">El abono fue de {format(m.amount, l.currency)}.</p>
      <InterestField loan={{ ...l, suggested_interest: null }} value={text} onChange={setText} error={value === null ? "Ese monto no se puede leer." : undefined} />
      <SheetFoot error={save.error} pending={save.isPending} label="Guardar intereses" />
    </form>
  );
}
