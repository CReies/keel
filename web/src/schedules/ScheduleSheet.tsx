import { useState, type FormEvent } from "react";
import { messageOf } from "../shared/lib/errors.ts";
import { request } from "../infrastructure/http/client.ts";
import { useAccounts } from "../features/accounts/facades/accounts.ts";
import { useSuggestions } from "../features/transactions/facades/transactions.ts";
import { useCategories } from "../features/categories/facades/categories.ts";
import { useWrite } from "../infrastructure/query/write.ts";
import type { FrequencyUnit } from "../api/types/FrequencyUnit";
import type { Schedule } from "../api/types/Schedule";
import type { ScheduleData } from "../api/types/ScheduleData";
import type { ScheduleDetail } from "../api/types/ScheduleDetail";
import { today } from "../shared/lib/dates.ts";
import { newId } from "../shared/lib/id.ts";
import { CURRENCY_NAME, parseAmount } from "../shared/lib/money.ts";
import { Link } from "../shared/ui/elements/Link.tsx";
import { navigate } from "../shared/lib/route.ts";
import { Sheet } from "../shared/ui/layouts/Sheet.tsx";
import { notify } from "../shared/lib/toasts.ts";
import { AmountInput } from "../shared/ui/blocks/AmountInput.tsx";
import { CategoryOptions } from "../shared/ui/blocks/CategoryOptions.tsx";
import { Field } from "../shared/ui/blocks/Field.tsx";
import { UNIT_NAME, draftOfDates, everyLabel, monthEndQuestion, parseEvery, recurrenceOf, schedulePath, type DatesDraft } from "./model.ts";

type Props = { schedule?: Schedule; open: boolean; onClose: () => void };

export function ScheduleSheet(p: Props) {
  return (
    <Sheet title={p.schedule ? "Editar programado" : "Programar"} open={p.open} onClose={p.onClose}>
      <EditForm {...p} />
    </Sheet>
  );
}

const KINDS = { expense: "Pago", income: "Ingreso", transfer: "Transferencia" } as const;
type Kind = keyof typeof KINDS;
const NEXT: Record<Kind, string> = { expense: "Próximo pago", income: "Próximo ingreso", transfer: "Próxima transferencia" };

function EditForm({ schedule: s, onClose }: Props) {
  const { data: allAccounts = [], isSuccess } = useAccounts();
  const { data: categories = [] } = useCategories();
  const { data: suggestions } = useSuggestions();
  const [id] = useState(newId);
  const [kind, setKind] = useState<Kind>((s?.kind as Kind) ?? "expense");
  const [name, setName] = useState(s?.name ?? "");
  const [amount, setAmount] = useState("");
  const [chosenAccount, setAccount] = useState(s?.account_id);
  const [chosenTarget, setTarget] = useState(s?.to_account_id ?? undefined);
  const [category, setCategory] = useState(s?.category_id ?? "");
  const [subscription, setSubscription] = useState(s?.subscription ?? false);
  const [automatic, setAutomatic] = useState(s?.automatic ?? false);
  const [chosenGmf, setGmf] = useState(s?.charges_gmf);
  const [initial] = useState(() => draftOfDates(s, today()));
  const [dates, setDates] = useState<DatesDraft>(initial);
  const [submitted, setSubmitted] = useState(false);
  const save = useWrite((d: ScheduleData & { amount?: number }) =>
    s ? request<ScheduleDetail>("PUT", `/schedules/${s.id}`, { ...d, version: s.version }) : request<ScheduleDetail>("POST", "/schedules", { ...d, id }),
  );

  const isTransfer = kind === "transfer";
  const usable = allAccounts.filter((a) => (!a.archived || a.id === s?.account_id || a.id === s?.to_account_id) && a.kind !== (isTransfer ? "card" : "loan"));
  const account = usable.find((a) => a.id === (chosenAccount ?? suggestions?.account_id)) ?? usable[0];
  if (isSuccess && !account) {
    return (
      <div className="empty">
        <p>Para programar un pago necesitas una cuenta.</p>
        <Link className="button strong" href="/cuentas" onClick={onClose}>
          Ir a cuentas
        </Link>
      </div>
    );
  }
  const others = usable.filter((a) => a.id !== account?.id && a.currency === account?.currency);
  const target = others.find((a) => a.id === chosenTarget) ?? others[0];
  const paysGmf = kind !== "income" && account?.currency === "COP" && (account.kind !== "card" || account.charges_gmf);
  const gmf = paysGmf && (chosenGmf ?? account.charges_gmf);
  const question = monthEndQuestion(dates.unit, dates.start);
  const label = everyLabel(dates.unit);
  const recurrence = recurrenceOf(dates, initial, s);
  const value = parseAmount(amount);
  const errors = {
    name: name.trim() ? undefined : "Escribe un nombre.",
    amount: s || value ? undefined : "Escribe el monto.",
    target: isTransfer && !target ? "Necesitas otra cuenta con la misma moneda." : undefined,
    every: label && parseEvery(dates.every) === null ? "Entre 1 y 366." : undefined,
    until: dates.unit !== "once" && dates.until && dates.until < dates.start ? "No puede ser antes de la próxima fecha." : undefined,
  };
  const show = (e: string | undefined) => (submitted ? e : undefined);
  const change = (c: Partial<DatesDraft>) => setDates({ ...dates, ...c });

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (Object.values(errors).some(Boolean) || !recurrence || !account) {
      const form = e.currentTarget;
      requestAnimationFrame(() => form.querySelector<HTMLElement>("[aria-invalid]")?.focus());
      return;
    }
    save.mutate(
      {
        name: name.trim(),
        kind,
        account_id: account.id,
        to_account_id: isTransfer ? target!.id : null,
        category_id: (!isTransfer && category) || null,
        charges_gmf: gmf,
        subscription: kind === "expense" && subscription,
        automatic,
        recurrence,
        ...(!s && { amount: value! }),
      },
      {
        onSuccess() {
          onClose();
          notify(s ? "Programado guardado" : `${name.trim()} programado`);
          if (!s) navigate(schedulePath(id));
        },
      },
    );
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      {!s && (
        <fieldset className="segment">
          <legend className="sr-only">Qué se programa</legend>
          {(Object.keys(KINDS) as Kind[]).map((k) => (
            <label key={k}>
              <input
                type="radio"
                name="schedule-kind"
                checked={kind === k}
                onChange={() => {
                  setKind(k);
                  setCategory("");
                }}
              />
              <span>{KINDS[k]}</span>
            </label>
          ))}
        </fieldset>
      )}
      <Field label="Nombre" error={show(errors.name)} help="Como aparece en el banco, para reconocerlo.">
        {(a) => <input {...a} value={name} maxLength={60} autoComplete="off" onChange={(e) => setName(e.target.value)} />}
      </Field>
      {!s && (
        <Field className="large" label={`Monto en ${CURRENCY_NAME[account?.currency ?? "COP"].toLowerCase()}`} error={show(errors.amount)}>
          {(a) => <AmountInput {...a} value={amount} onChange={setAmount} placeholder="0" />}
        </Field>
      )}
      <div className="pair">
        <Field label={isTransfer ? "Desde" : "Cuenta"}>
          {(a) => (
            <select {...a} value={account?.id} onChange={(e) => setAccount(e.target.value)}>
              {usable
                .filter((x) => !s || x.currency === s.currency)
                .map((x) => (
                  <option key={x.id} value={x.id}>
                    {x.name}
                  </option>
                ))}
            </select>
          )}
        </Field>
        {isTransfer ? (
          <Field label="Hacia" error={errors.target}>
            {(a) => (
              <select {...a} value={target?.id} disabled={!target} onChange={(e) => setTarget(e.target.value)}>
                {others.map((x) => (
                  <option key={x.id} value={x.id}>
                    {x.name}
                  </option>
                ))}
              </select>
            )}
          </Field>
        ) : (
          <Field label="Categoría">
            {(a) => (
              <select {...a} value={category} onChange={(e) => setCategory(e.target.value)}>
                <option value="">Sin categoría</option>
                <CategoryOptions categories={categories.filter((c) => !c.system)} kind={kind as "expense"} />
              </select>
            )}
          </Field>
        )}
      </div>
      <div className="pair">
        <Field label="Se repite">
          {(a) => (
            <select {...a} value={dates.unit} onChange={(e) => change({ unit: e.target.value as FrequencyUnit, every: e.target.value === "day" ? "30" : "1" })}>
              {(Object.keys(UNIT_NAME) as FrequencyUnit[]).map((u) => (
                <option key={u} value={u}>
                  {UNIT_NAME[u]}
                </option>
              ))}
            </select>
          )}
        </Field>
        {label && (
          <Field label={label} error={show(errors.every)}>
            {(a) => <input {...a} value={dates.every} inputMode="numeric" maxLength={3} autoComplete="off" onChange={(e) => change({ every: e.target.value })} />}
          </Field>
        )}
      </div>
      <Field label={NEXT[kind]}>
        {(a) => <input {...a} type="date" min={s ? undefined : today()} max="2100-12-31" value={dates.start} onChange={(e) => e.target.value && change({ start: e.target.value })} />}
      </Field>
      {question && (
        <label className="check">
          <input type="checkbox" checked={dates.monthEnd} onChange={(e) => change({ monthEnd: e.target.checked })} />
          {question}
        </label>
      )}
      <fieldset className="segment">
        <legend>Cuando llegue la fecha</legend>
        {[false, true].map((v) => (
          <label key={String(v)}>
            <input type="radio" name="automatic" checked={automatic === v} onChange={() => setAutomatic(v)} />
            <span>{v ? "Registrarlo solo" : "Preguntarme"}</span>
          </label>
        ))}
      </fieldset>
      {kind === "expense" && (
        <label className="check">
          <input type="checkbox" checked={subscription} onChange={(e) => setSubscription(e.target.checked)} />
          Es una suscripción
        </label>
      )}
      {paysGmf && (
        <label className="check">
          <input type="checkbox" checked={gmf} onChange={(e) => setGmf(e.target.checked)} />
          Sumar el 4x1000
        </label>
      )}
      {dates.unit !== "once" && (
        <details open={Boolean(dates.until)}>
          <summary>Tiene fecha final</summary>
          <Field label="Último día" help="Vacío si no termina." error={show(errors.until)}>
            {(a) => <input {...a} type="date" min={dates.start} max="2100-12-31" value={dates.until} onChange={(e) => change({ until: e.target.value })} />}
          </Field>
        </details>
      )}
      <footer className="sheet-foot">
        {save.isError && (
          <p className="error" role="alert">
            {messageOf(save.error)}
          </p>
        )}
        <button className="button strong" disabled={save.isPending}>
          {save.isPending ? "Guardando…" : s ? "Guardar cambios" : "Programar"}
        </button>
      </footer>
    </form>
  );
}
