import { useState, type FormEvent } from "react";
import type { Account } from "../../../../api/types/accounts/Account";
import type { CdtTerms } from "../../../../api/types/investments/CdtTerms";
import type { CdtView } from "../../../../api/types/investments/CdtView";
import type { Payout } from "../../../../api/types/investments/Payout";
import type { Place } from "../../../../api/types/investments/Place";
import { addDays, today } from "../../../../shared/lib/dates.ts";
import { pluralize } from "../../../../shared/lib/money/money.ts";
import { AmountInput } from "../../../../shared/ui/blocks/AmountInput.tsx";
import { Field } from "../../../../shared/ui/blocks/Field.tsx";
import { PastDate } from "../../../../shared/ui/blocks/PastDate.tsx";
import { SheetFoot } from "../../../../shared/ui/blocks/SheetFoot.tsx";
import { cashAccounts } from "../../../accounts/model/accounts.ts";
import { PAYOUT_NAME } from "../../model/investments.ts";
import { placeDraft, placeOf } from "../../model/place.ts";
import { daysOf, draftOfTerms, termsErrors, type TermsDraft, type TermsMode } from "../../model/terms.ts";
import { MoneyAccount } from "../MoneyAccount.tsx";
import { PlaceFields } from "../PlaceFields.tsx";
import { tr } from "../../../../shared/language/tr.ts";

type Props = {
  mode: TermsMode;
  cdt?: CdtView | undefined;
  /** The investment account where it starts. */
  account?: string | undefined;
  accounts: Account[];
  pending: boolean;
  error: unknown;
  onSubmit: (d: TermsDraft, place: Place, from: Account | undefined) => void;
};

export function TermsForm({ mode, cdt, account, accounts, pending, error, onSubmit }: Props) {
  const renewing = mode === "renew";
  const [draft, setDraft] = useState(() => draftOfTerms(cdt, renewing, today()));
  const [place, setPlace] = useState(() => placeDraft(account));
  const [chosenSource, setSource] = useState<string>();
  const [submitted, setSubmitted] = useState(false);
  const { place: target, error: placeError, chosen, currency } = placeOf(accounts, place);
  const change = (c: Partial<TermsDraft>) => setDraft((d) => ({ ...d, ...c }));

  // What was imported is already inside; for a new account, the money comes from a bank.
  const cash = cashAccounts(accounts, currency);
  const source = chosenSource ?? (chosen ? "" : (cash[0]?.id ?? ""));
  const days = daysOf(draft);
  const errors = { ...termsErrors(draft, renewing), place: cdt ? undefined : placeError };
  const shown = (e: string | undefined) => (submitted ? e : undefined);

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (!Object.values(errors).some(Boolean)) onSubmit(draft, target, accounts.find((a) => a.id === source));
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      {renewing && (
        <Field className="large" label={tr("Recibiste, con el capital")} error={shown(errors.received)} help={tr("Lo que dice el banco, ya descontada la retención.")}>
          {(a) => <AmountInput {...a} currency={currency} value={draft.received} onChange={(received) => change({ received })} placeholder="0" />}
        </Field>
      )}
      <Field label={tr("Nombre")} error={shown(errors.name)}>
        {(a) => <input {...a} value={draft.name} maxLength={80} autoComplete="off" placeholder={tr("CDT 180 días")} onChange={(e) => change({ name: e.target.value })} />}
      </Field>
      {!cdt && <PlaceFields accounts={accounts} draft={place} onChange={setPlace} error={shown(errors.place)} />}
      <div className="pair">
        <Field label={renewing ? tr("Capital del nuevo") : tr("Capital")} error={shown(errors.capital)}>
          {(a) => <AmountInput {...a} currency={currency} value={draft.principal} onChange={(principal) => change({ principal })} placeholder="0" />}
        </Field>
        <Percent label={tr("Tasa E.A. (%)")} value={draft.annual} error={shown(errors.annual)} onChange={(annual) => change({ annual })} />
      </div>
      <div className="pair">
        <PastDate label={renewing ? tr("Renovado el") : tr("Abierto el")} value={draft.opened} onChange={(opened) => change({ opened })} />
        <Field label={tr("Vence el")} error={shown(errors.maturity)} help={days > 0 ? pluralize(days, "día") : undefined}>
          {(a) => <input {...a} type="date" min={addDays(draft.opened, 1)} max="2100-12-31" value={draft.maturity} onChange={(e) => change({ maturity: e.target.value })} />}
        </Field>
      </div>
      <Field label={tr("Paga los intereses")}>
        {(a) => (
          <select {...a} value={draft.payout} onChange={(e) => change({ payout: e.target.value as Payout })}>
            {Object.entries(PAYOUT_NAME).map(([k, n]) => (
              <option key={k} value={k}>
                {n}
              </option>
            ))}
          </select>
        )}
      </Field>
      {!cdt && <MoneyAccount label={tr("El dinero salió de")} stays={tr("Ya está en la cuenta de inversión")} options={cash} value={source} onChange={setSource} />}
      <details>
        <summary>{tr("Más detalles")}</summary>
        <div className="pair">
          <Field label={tr("Año de")} help={tr("Lo dice el certificado.")}>
            {(a) => (
              <select {...a} value={draft.dayCount} onChange={(e) => change({ dayCount: e.target.value as CdtTerms["day_count"] })}>
                <option value="365">{tr("365 días")}</option>
                <option value="360">{tr("360 días")}</option>
              </select>
            )}
          </Field>
          <Percent label={tr("Retención (%)")} value={draft.withholding} error={shown(errors.withholding)} onChange={(withholding) => change({ withholding })} />
        </div>
      </details>
      <SheetFoot error={error} pending={pending} label={renewing ? tr("Renovar") : tr("Guardar CDT")} />
    </form>
  );
}

const Percent = ({ label, value, error, onChange }: { label: string; value: string; error: string | undefined; onChange: (v: string) => void }) => (
  <Field label={label} error={error}>
    {(a) => <input {...a} value={value} inputMode="decimal" autoComplete="off" onChange={(e) => onChange(e.target.value)} />}
  </Field>
);
