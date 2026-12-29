import { useState, type FormEvent } from "react";
import type { Account } from "../../../../api/types/accounts/Account";
import type { Category } from "../../../../api/types/categories/Category";
import type { Schedule } from "../../../../api/types/schedules/Schedule";
import type { ScheduleData } from "../../../../api/types/schedules/ScheduleData";
import { today } from "../../../../shared/lib/dates.ts";
import { parseAmount } from "../../../../shared/lib/money/money.ts";
import { AmountInput } from "../../../../shared/ui/blocks/AmountInput.tsx";
import { CategoryOptions } from "../../../../shared/ui/blocks/CategoryOptions.tsx";
import { Field } from "../../../../shared/ui/blocks/Field.tsx";
import { SheetFoot } from "../../../../shared/ui/blocks/SheetFoot.tsx";
import { Link } from "../../../../shared/ui/elements/Link.tsx";
import { dateErrors, draftOfDates, recurrenceOf, type DatesDraft } from "../../model/schedules.ts";
import { AccountSelect } from "./AccountSelect.tsx";
import { LastDay, RecurrenceFields } from "./RecurrenceFields.tsx";
import { currencyName } from "../../../../shared/lib/money/currencies.ts";
import { isTaxed, mainCurrency, taxName } from "../../../../shared/lib/region.ts";
import { tr } from "../../../../shared/language/tr.ts";

const KINDS = { expense: tr("Pago"), income: tr("Ingreso"), transfer: tr("Transferencia") } as const;
type Kind = keyof typeof KINDS;
const NEXT: Record<Kind, string> = { expense: tr("Próximo pago"), income: tr("Próximo ingreso"), transfer: tr("Próxima transferencia") };

type Props = {
  schedule?: Schedule;
  accounts: Account[];
  /** While they are not, there may still be one. */
  accountsKnown: boolean;
  categories: Category[];
  /** The account that is used the most. */
  suggested: string | null | undefined;
  pending: boolean;
  error: unknown;
  /** Of one that already exists the amount is not asked: it has its own sheet. */
  onSubmit: (d: ScheduleData, amount: number) => void;
  onLeave: () => void;
};

export function ScheduleForm({ schedule: s, categories, pending, error, onSubmit, onLeave, ...p }: Props) {
  const [kind, setKind] = useState<Kind>((s?.kind as Kind) ?? "expense");
  const [name, setName] = useState(s?.name ?? "");
  const [amount, setAmount] = useState("");
  const [category, setCategory] = useState(s?.category_id ?? "");
  const [subscription, setSubscription] = useState(s?.subscription ?? false);
  const [automatic, setAutomatic] = useState(s?.automatic ?? false);
  const [chosenGmf, setGmf] = useState(s?.charges_gmf);
  const [initial] = useState(() => draftOfDates(s, today()));
  const [dates, setDates] = useState<DatesDraft>(initial);
  const [submitted, setSubmitted] = useState(false);
  const isTransfer = kind === "transfer";
  const { account, target, usable, others, setAccount, setTarget } = useChosen(s, p.accounts, p.suggested, isTransfer);
  if (p.accountsKnown && !account) return <NoAccount onLeave={onLeave} />;

  const paysGmf = kind !== "income" && isTaxed(account?.currency) && (account?.kind !== "card" || account.charges_gmf);
  const currency = account?.currency ?? mainCurrency();
  const gmf = paysGmf && (chosenGmf ?? account?.charges_gmf ?? false);
  const recurrence = recurrenceOf(dates, initial, s);
  const value = parseAmount(amount);
  const errors = {
    name: name.trim() ? undefined : tr("Escribe un nombre."),
    amount: s || value ? undefined : tr("Escribe el monto."),
    target: isTransfer && !target ? tr("Necesitas otra cuenta con la misma moneda.") : undefined,
    ...dateErrors(dates),
  };
  const show = (e: string | undefined) => (submitted ? e : undefined);

  function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setSubmitted(true);
    if (Object.values(errors).some(Boolean) || !recurrence || !account) {
      const form = e.currentTarget;
      requestAnimationFrame(() => form.querySelector<HTMLElement>("[aria-invalid]")?.focus());
      return;
    }
    const data = {
      name: name.trim(),
      kind,
      account_id: account.id,
      to_account_id: isTransfer ? target!.id : null,
      category_id: (!isTransfer && category) || null,
      charges_gmf: gmf,
      subscription: kind === "expense" && subscription,
      automatic,
      recurrence,
    };
    onSubmit(data, value ?? 0);
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      {!s && (
        <KindField
          value={kind}
          onChange={(k) => {
            setKind(k);
            setCategory("");
          }}
        />
      )}
      <Field label={tr("Nombre")} error={show(errors.name)} help={tr("Como aparece en el banco, para reconocerlo.")}>
        {(a) => <input {...a} value={name} maxLength={60} autoComplete="off" onChange={(e) => setName(e.target.value)} />}
      </Field>
      {!s && (
        <Field className="large" label={tr("Monto en {currency}", { currency: currencyName(currency) })} error={show(errors.amount)}>
          {(a) => <AmountInput {...a} currency={currency} value={amount} onChange={setAmount} placeholder="0" />}
        </Field>
      )}
      <div className="pair">
        <AccountSelect label={isTransfer ? tr("Desde") : tr("Cuenta")} value={account?.id} accounts={usable.filter((x) => !s || x.currency === s.currency)} onChange={setAccount} />
        {isTransfer ? (
          <AccountSelect label={tr("Hacia")} value={target?.id} accounts={others} disabled={!target} error={errors.target} onChange={setTarget} />
        ) : (
          <Field label={tr("Categoría")}>
            {(a) => (
              <select {...a} value={category} onChange={(e) => setCategory(e.target.value)}>
                <option value="">{tr("Sin categoría")}</option>
                <CategoryOptions categories={categories.filter((c) => !c.system)} kind={kind} />
              </select>
            )}
          </Field>
        )}
      </div>
      <RecurrenceFields dates={dates} onChange={setDates} next={NEXT[kind]} min={s ? undefined : today()} error={show(errors.every)} />
      <fieldset className="segment">
        <legend>{tr("Cuando llegue la fecha")}</legend>
        {[false, true].map((v) => (
          <label key={String(v)}>
            <input type="radio" name="automatic" checked={automatic === v} onChange={() => setAutomatic(v)} />
            <span>{v ? tr("Registrarlo solo") : tr("Preguntarme")}</span>
          </label>
        ))}
      </fieldset>
      {kind === "expense" && <Check checked={subscription} onChange={setSubscription} label={tr("Es una suscripción")} />}
      {paysGmf && <Check checked={gmf} onChange={setGmf} label={tr("Sumar el {taxName}", { taxName: taxName() })} />}
      {dates.unit !== "once" && <LastDay dates={dates} onChange={setDates} error={show(errors.until)} />}
      <SheetFoot error={error} pending={pending} label={s ? tr("Guardar cambios") : tr("Programar")} />
    </form>
  );
}

/** The accounts of a schedule: the ones chosen or, until then, the most likely. */
function useChosen(s: Schedule | undefined, accounts: Account[], suggested: string | null | undefined, isTransfer: boolean) {
  const [chosenAccount, setAccount] = useState(s?.account_id);
  const [chosenTarget, setTarget] = useState(s?.to_account_id ?? undefined);
  const usable = accounts.filter((a) => (!a.archived || a.id === s?.account_id || a.id === s?.to_account_id) && a.kind !== (isTransfer ? "card" : "loan"));
  const account = usable.find((a) => a.id === (chosenAccount ?? suggested)) ?? usable[0];
  const others = usable.filter((a) => a.id !== account?.id && a.currency === account?.currency);
  const target = others.find((a) => a.id === chosenTarget) ?? others[0];
  return { account, target, usable, others, setAccount, setTarget };
}

const NoAccount = ({ onLeave }: { onLeave: () => void }) => (
  <div className="empty">
    <p>{tr("Para programar un pago necesitas una cuenta.")}</p>
    <Link className="button strong" href="/cuentas" onClick={onLeave}>
      {tr("Ir a cuentas")}
    </Link>
  </div>
);

const KindField = ({ value, onChange }: { value: Kind; onChange: (k: Kind) => void }) => (
  <fieldset className="segment">
    <legend className="sr-only">{tr("Qué se programa")}</legend>
    {(Object.keys(KINDS) as Kind[]).map((k) => (
      <label key={k}>
        <input type="radio" name="schedule-kind" checked={value === k} onChange={() => onChange(k)} />
        <span>{KINDS[k]}</span>
      </label>
    ))}
  </fieldset>
);

const Check = ({ checked, onChange, label }: { checked: boolean; onChange: (v: boolean) => void; label: string }) => (
  <label className="check">
    <input type="checkbox" checked={checked} onChange={(e) => onChange(e.target.checked)} />
    {label}
  </label>
);
