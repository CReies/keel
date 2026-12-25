import { useState, type FormEvent } from "react";
import { request } from "../infrastructure/http/client.ts";
import { useAccounts } from "../features/accounts/facades/accounts.ts";
import { useWrite } from "../infrastructure/query/write.ts";
import type { CdtReceipt } from "../api/types/CdtReceipt";
import type { CdtTerms } from "../api/types/CdtTerms";
import type { CdtView } from "../api/types/CdtView";
import type { Currency } from "../api/types/Currency";
import type { Payout } from "../api/types/Payout";
import { addDays, daysBetween, today } from "../shared/lib/dates.ts";
import { newId } from "../shared/lib/id.ts";
import { pluralize, parseAmount, toInput } from "../shared/lib/money.ts";
import { navigate } from "../shared/lib/route.ts";
import { Sheet } from "../shared/ui/layouts/Sheet.tsx";
import { notify } from "../shared/lib/toasts.ts";
import { AmountInput } from "../shared/ui/blocks/AmountInput.tsx";
import { Field } from "../shared/ui/blocks/Field.tsx";
import { MoneyAccount, PlaceFields, placeDraft, usePlace } from "./fields.tsx";
import { PastDate } from "../shared/ui/blocks/PastDate.tsx";
import { SheetFoot } from "../shared/ui/blocks/SheetFoot.tsx";
import { PAYOUT_NAME, cdtPath } from "./model.ts";
import { cashAccounts } from "../features/accounts/model/accounts.ts";
import { isPercent } from "../shared/lib/decimal.ts";

type Mode = { cdt?: undefined; account?: string | undefined } | { cdt: CdtView; renewing: boolean };
type SheetProps = { open: boolean; onClose: () => void };

/** Opens one, corrects it or renews it. */
export function CdtSheet(p: Mode & SheetProps) {
  const title = !p.cdt ? "Agregar CDT" : p.renewing ? "Renovar CDT" : "Editar CDT";
  return (
    <Sheet title={title} open={p.open} onClose={p.onClose}>
      <TermsForm {...p} />
    </Sheet>
  );
}

function TermsForm(p: Mode & SheetProps) {
  const { cdt, onClose } = p;
  const renewing = Boolean(cdt && p.renewing);
  const old = cdt?.terms;
  const { data: accounts = [] } = useAccounts();
  const [ids] = useState(() => ({ cdt: newId(), transaction: newId() }));
  const [place, setPlace] = useState(() => placeDraft("account" in p ? p.account : undefined));
  const [name, setName] = useState(cdt?.name ?? "");
  const [received, setReceived] = useState(cdt ? toInput(cdt.at_maturity) : "");
  const [principal, setPrincipal] = useState(old ? toInput(renewing ? cdt!.at_maturity : old.principal) : "");
  const [annual, setAnnual] = useState(old?.annual.replace(".", ",") ?? "");
  const start = renewing ? (old!.maturity < today() ? old!.maturity : today()) : (old?.opened ?? today());
  const [opened, setOpened] = useState(start);
  const [maturity, setMaturity] = useState(old ? (renewing ? addDays(start, daysBetween(old.opened, old.maturity)) : old.maturity) : "");
  const [dayCount, setDayCount] = useState<CdtTerms["day_count"]>(old?.day_count ?? "365");
  const [payout, setPayout] = useState<Payout>(old?.payout ?? "maturity");
  const [withholding, setWithholding] = useState(old?.withholding.replace(".", ",") ?? "4");
  const [chosenSource, setSource] = useState<string>();
  const [submitted, setSubmitted] = useState(false);
  const { place: target, error: placeError, chosen, currency } = usePlace(place);

  // What was imported is already inside; for a new account, the money comes from a bank.
  const source = chosenSource ?? (chosen ? "" : (cashAccounts(accounts, currency)[0]?.id ?? ""));
  const from = accounts.find((a) => a.id === source);
  const capital = parseAmount(principal);
  const got = parseAmount(received);
  const days = maturity ? daysBetween(opened, maturity) : 0;
  const errors = {
    name: name.trim() ? undefined : "Escribe un nombre para reconocerlo.",
    capital: capital && capital > 0 ? (renewing && got && capital > got ? "No puede ser más de lo que recibiste." : undefined) : "Escribe el capital.",
    annual: isPercent(annual) ? undefined : "Escribe la tasa, como 9,5.",
    withholding: isPercent(withholding) ? undefined : "Escribe un porcentaje.",
    maturity: days > 0 ? undefined : "Debe ser después de la apertura.",
    received: !renewing || got ? undefined : "Escribe cuánto recibiste.",
    place: cdt ? undefined : placeError,
  };
  const shown = (e: string | undefined) => (submitted ? e : undefined);

  const save = useWrite((terms: CdtTerms) => {
    const common = { name: name.trim(), terms };
    if (cdt && renewing) return request<CdtView>("POST", `/cdts/${cdt.id}/renewal`, { ...common, id: ids.cdt, date: opened, amount: got });
    if (cdt) return request<CdtView>("PUT", `/cdts/${cdt.id}`, { ...common, version: cdt.version });
    return request<CdtView>("POST", "/cdts", {
      ...common,
      id: ids.cdt,
      place: target,
      funding: from ? { transaction_id: ids.transaction, account_id: from.id, charges_gmf: from.charges_gmf } : null,
    });
  });

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (Object.values(errors).some(Boolean)) return;
    save.mutate(
      { principal: capital!, annual: annual.trim(), opened, maturity, day_count: dayCount, payout, withholding: withholding.trim() },
      {
        onSuccess(saved) {
          onClose();
          notify(!cdt ? "CDT agregado" : renewing ? "CDT renovado" : "CDT guardado");
          if (!cdt || renewing) navigate(cdtPath(saved.id));
        },
      },
    );
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      {renewing && (
        <Field className="large" label="Recibiste, con el capital" error={shown(errors.received)} help="Lo que dice el banco, ya descontada la retención.">
          {(a) => <AmountInput {...a} value={received} onChange={setReceived} placeholder="0" />}
        </Field>
      )}
      <Field label="Nombre" error={shown(errors.name)}>
        {(a) => <input {...a} value={name} maxLength={80} autoComplete="off" placeholder="CDT 180 días" onChange={(e) => setName(e.target.value)} />}
      </Field>
      {!cdt && <PlaceFields draft={place} onChange={setPlace} error={shown(errors.place)} />}
      <div className="pair">
        <Field label={renewing ? "Capital del nuevo" : "Capital"} error={shown(errors.capital)}>
          {(a) => <AmountInput {...a} value={principal} onChange={setPrincipal} placeholder="0" />}
        </Field>
        <Field label="Tasa E.A. (%)" error={shown(errors.annual)}>
          {(a) => <input {...a} value={annual} inputMode="decimal" autoComplete="off" onChange={(e) => setAnnual(e.target.value)} />}
        </Field>
      </div>
      <div className="pair">
        <PastDate label={renewing ? "Renovado el" : "Abierto el"} value={opened} onChange={setOpened} />
        <Field label="Vence el" error={shown(errors.maturity)} help={days > 0 ? pluralize(days, "día") : undefined}>
          {(a) => <input {...a} type="date" min={addDays(opened, 1)} max="2100-12-31" value={maturity} onChange={(e) => setMaturity(e.target.value)} />}
        </Field>
      </div>
      <Field label="Paga los intereses">
        {(a) => (
          <select {...a} value={payout} onChange={(e) => setPayout(e.target.value as Payout)}>
            {Object.entries(PAYOUT_NAME).map(([k, n]) => (
              <option key={k} value={k}>
                {n}
              </option>
            ))}
          </select>
        )}
      </Field>
      {!cdt && <MoneyAccount label="El dinero salió de" stays="Ya está en la cuenta de inversión" currency={currency} value={source} onChange={setSource} />}
      <details>
        <summary>Más detalles</summary>
        <div className="pair">
          <Field label="Año de" help="Lo dice el certificado.">
            {(a) => (
              <select {...a} value={dayCount} onChange={(e) => setDayCount(e.target.value as CdtTerms["day_count"])}>
                <option value="365">365 días</option>
                <option value="360">360 días</option>
              </select>
            )}
          </Field>
          <Field label="Retención (%)" error={shown(errors.withholding)}>
            {(a) => <input {...a} value={withholding} inputMode="decimal" autoComplete="off" onChange={(e) => setWithholding(e.target.value)} />}
          </Field>
        </div>
      </details>
      <SheetFoot error={save.error} pending={save.isPending} label={renewing ? "Renovar" : "Guardar CDT"} />
    </form>
  );
}

/** Records an interest payment or the end of the CDT, with what really arrived. */
export function ReceiptSheet(p: { cdt: CdtView; currency: Currency; payment?: { date: string; amount: number } } & SheetProps) {
  return (
    <Sheet title={p.payment ? "Registrar intereses" : "Registrar el vencimiento"} open={p.open} onClose={p.onClose}>
      <ReceiptForm {...p} />
    </Sheet>
  );
}

function ReceiptForm({ cdt, currency, payment, onClose }: { cdt: CdtView; currency: Currency; payment?: { date: string; amount: number } } & SheetProps) {
  const { data: accounts = [] } = useAccounts();
  const [id] = useState(newId);
  const due = payment?.date ?? cdt.terms.maturity;
  const [amount, setAmount] = useState(toInput(payment?.amount ?? cdt.at_maturity));
  const [date, setDate] = useState(due < today() ? due : today());
  const [chosen, setChosen] = useState<string>();
  const [submitted, setSubmitted] = useState(false);
  const to = chosen ?? cashAccounts(accounts, currency)[0]?.id ?? "";
  const path = payment ? `/cdts/${cdt.id}/payments/${payment.date}` : `/cdts/${cdt.id}/closing`;
  const save = useWrite((r: CdtReceipt) => request<CdtView>("PUT", path, r));
  const undo = useWrite(() => request<CdtView>("DELETE", path));
  const value = parseAmount(amount);
  const early = !payment && date < cdt.terms.maturity;

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (!value) return;
    // The row disappears once answered: the notice hangs from the promise, which outlives it.
    save.mutateAsync({ date, amount: value, transaction_id: id, to_account_id: to || null }).then(
      () => {
        onClose();
        notify(payment ? "Intereses registrados" : `${cdt.name} terminado`, () => undo.mutateAsync(undefined).then(() => notify("Deshecho")));
      },
      () => {},
    );
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <Field
        className="large"
        label={payment ? "Recibiste" : "Recibiste, con el capital"}
        error={submitted && !value ? "Escribe cuánto recibiste." : undefined}
        help="Es un cálculo, ya descontada la retención. Cámbialo por lo que dice el banco."
      >
        {(a) => <AmountInput {...a} value={amount} onChange={setAmount} placeholder="0" />}
      </Field>
      <PastDate label="Fecha" value={date} onChange={setDate} help={early ? "Es antes del vencimiento." : undefined} />
      <MoneyAccount label="El dinero llegó a" stays="Se quedó en la cuenta de inversión" currency={currency} value={to} onChange={setChosen} />
      <SheetFoot error={save.error} pending={save.isPending} label="Registrar" />
    </form>
  );
}
