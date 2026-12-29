import { readStages } from "../model/goals.ts";
import { useState, type FormEvent } from "react";
import type { Account } from "../../../api/types/accounts/Account";
import type { Currency } from "../../../api/types/shared/Currency";
import type { Goal } from "../../../api/types/goals/Goal";
import type { GoalData } from "../../../api/types/goals/GoalData";
import type { GoalKind } from "../../../api/types/goals/GoalKind";
import type { GoalTotal } from "../../../api/types/goals/GoalTotal";
import { format, parseAmount, pluralize, toInput } from "../../../shared/lib/money/money.ts";
import { AmountInput } from "../../../shared/ui/blocks/AmountInput.tsx";
import { CurrencyField } from "../../../shared/ui/blocks/CurrencyField.tsx";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { SheetFoot } from "../../../shared/ui/blocks/SheetFoot.tsx";
import { currenciesIn } from "../../accounts/model/accounts.ts";
import { mainCurrency } from "../../../shared/lib/region.ts";
import { tr } from "../../../shared/language/tr.ts";

const MONTHS = [1, 2, 3, 4, 5, 6, 9, 12];

type Props = {
  goal?: Goal;
  accounts: Account[];
  totals: GoalTotal[];
  pending: boolean;
  error: unknown;
  onSubmit: (d: GoalData, currency: Currency) => void;
};

export function GoalForm({ goal: g, accounts, totals, pending, error, onSubmit }: Props) {
  const [kind, setKind] = useState<GoalKind>(g?.kind ?? "saving");
  const [name, setName] = useState(g?.name ?? "");
  const [currency, setCurrency] = useState<Currency>(g?.currency ?? mainCurrency());
  const [months, setMonths] = useState(g?.months ?? 3);
  const [typed, setTarget] = useState(g ? toInput(g.target) : undefined);
  const [stops, setStops] = useState(() => g?.milestones.flatMap((m) => (m.months ? [m.months] : [])) ?? []);
  const [amounts, setAmounts] = useState(() => g?.milestones.flatMap((m) => (m.months ? [] : [toInput(m.amount)])) ?? []);
  const [deadline, setDeadline] = useState(g?.deadline ?? "");
  const [submitted, setSubmitted] = useState(false);
  const emergency = kind === "emergency";
  const expenses = totals.find((t) => t.currency === currency)?.monthly_expenses ?? null;
  // Until something else is typed, the target is what those months cost.
  const target = typed ?? (emergency && expenses ? toInput(Math.round((expenses * months) / 100) * 100) : "");
  const value = parseAmount(target);
  const shownName = name || (emergency ? tr("Fondo de emergencia") : "");
  const milestones = emergency ? stops.filter((m) => m < months) : readStages(amounts, value);
  const errors = {
    name: shownName.trim() ? undefined : tr("Escribe para qué ahorras."),
    target: value ? undefined : tr("Escribe cuánto necesitas."),
    stages: milestones ? undefined : tr("Cada etapa es un monto menor que la meta."),
  };

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (errors.name || errors.target || errors.stages) return;
    onSubmit({ name: shownName.trim(), kind, target: value!, months: emergency ? months : null, deadline: deadline || null, milestones }, currency);
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <fieldset className="segment">
        <legend className="sr-only">{tr("Para qué es")}</legend>
        {(["saving", "emergency"] as const).map((k) => (
          <label key={k}>
            <input type="radio" name="goal-kind" checked={kind === k} onChange={() => setKind(k)} />
            <span>{k === "saving" ? tr("Una meta") : tr("Emergencias")}</span>
          </label>
        ))}
      </fieldset>
      <Field label={tr("Nombre")} error={submitted ? errors.name : undefined}>
        {(a) => <input {...a} value={shownName} maxLength={60} autoComplete="off" onChange={(e) => setName(e.target.value)} />}
      </Field>
      {!g && <CurrencyField value={currency} currencies={currenciesIn(accounts, currency)} onChange={setCurrency} />}
      {emergency && (
        <Field label={tr("Meses de gastos que cubre")} help={expenses ? tr("Gastas en promedio {amount} al mes.", { amount: format(expenses, currency) }) : tr("Todavía no hay un mes completo de gastos para calcularlo.")}>
          {(a) => (
            <select
              {...a}
              value={months}
              onChange={(e) => {
                setMonths(Number(e.target.value));
                if (expenses) setTarget(undefined);
              }}
            >
              {(MONTHS.includes(months) ? MONTHS : [...MONTHS, months]).map((m) => (
                <option key={m} value={m}>
                  {pluralize(m, "mes", "meses")}
                </option>
              ))}
            </select>
          )}
        </Field>
      )}
      <div className="pair">
        <Field label={tr("Necesito")} error={submitted ? errors.target : undefined}>
          {(a) => <AmountInput {...a} currency={currency} value={target} onChange={setTarget} placeholder="0" />}
        </Field>
        <Field label={tr("Para el (opcional)")}>
          {(a) => <input {...a} type="date" min="1990-01-01" max="2100-12-31" value={deadline} onChange={(e) => setDeadline(e.target.value)} />}
        </Field>
      </div>
      {emergency ? (
        months > 1 && <MonthStages before={months} chosen={stops} onChange={setStops} />
      ) : (
        <AmountStages currency={currency} texts={amounts} onChange={setAmounts} error={submitted ? errors.stages : undefined} />
      )}
      <SheetFoot error={error} pending={pending} label={tr("Guardar objetivo")} />
    </form>
  );
}

/** Months of expenses where the emergency fund stops on its way. */
function MonthStages({ before, chosen, onChange }: { before: number; chosen: number[]; onChange: (m: number[]) => void }) {
  const options = [...new Set([...MONTHS, ...chosen])].filter((m) => m < before).sort((a, b) => a - b);
  return (
    <fieldset className="stages">
      <legend>{tr("Etapas para llegar a {count} (opcional)", { count: pluralize(before, "mes", "meses") })}</legend>
      <div className="stage-checks">
        {options.map((m) => (
          <label key={m} className="check">
            <input type="checkbox" checked={chosen.includes(m)} onChange={(e) => onChange(e.target.checked ? [...chosen, m] : chosen.filter((x) => x !== m))} />
            {pluralize(m, "mes", "meses")}
          </label>
        ))}
      </div>
    </fieldset>
  );
}

const MAX_STAGES = 12;

/** Amounts where any other goal stops on its way. */
function AmountStages({ currency, texts, onChange, error }: { currency: Currency; texts: string[]; onChange: (t: string[]) => void; error: string | undefined }) {
  return (
    <fieldset className="stages">
      <legend>{tr("Etapas (opcional)")}</legend>
      {texts.map((t, i) => (
        <div key={i} className="stage">
          <AmountInput currency={currency} aria-label={tr("Etapa {value}", { value: i + 1 })} value={t} onChange={(v) => onChange(texts.with(i, v))} placeholder="0" />
          <button type="button" className="button quiet" aria-label={tr("Quitar la etapa {value}", { value: i + 1 })} onClick={() => onChange(texts.toSpliced(i, 1))}>
            {tr("Quitar")}
          </button>
        </div>
      ))}
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      {texts.length < MAX_STAGES && (
        <button type="button" className="button" onClick={() => onChange([...texts, ""])}>
          {tr("Agregar etapa")}
        </button>
      )}
    </fieldset>
  );
}
