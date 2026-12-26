import { useState, type FormEvent } from "react";
import { request } from "../infrastructure/http/client.ts";
import { useAccounts, useGoals } from "../api/queries.ts";
import { useCategories } from "../features/categories/facades/categories.ts";
import { useWrite } from "../infrastructure/query/write.ts";
import type { Currency } from "../api/types/Currency";
import type { Goal } from "../api/types/Goal";
import type { GoalAccount } from "../api/types/GoalAccount";
import type { GoalClosingInput } from "../api/types/GoalClosingInput";
import type { GoalData } from "../api/types/GoalData";
import type { GoalKind } from "../api/types/GoalKind";
import type { GoalShare } from "../api/types/GoalShare";
import { PastDate } from "../shared/ui/blocks/PastDate.tsx";
import { SheetFoot } from "../shared/ui/blocks/SheetFoot.tsx";
import { today } from "../shared/lib/dates.ts";
import { newId } from "../shared/lib/id.ts";
import { CURRENCY_NAME, format, parseAmount, pluralize, toInput } from "../shared/lib/money.ts";
import { navigate } from "../shared/lib/route.ts";
import { Sheet } from "../shared/ui/layouts/Sheet.tsx";
import { notify } from "../shared/lib/toasts.ts";
import { Amount } from "../shared/ui/elements/Amount.tsx";
import { AmountInput } from "../shared/ui/blocks/AmountInput.tsx";
import { CategoryOptions } from "../shared/ui/blocks/CategoryOptions.tsx";
import { Field } from "../shared/ui/blocks/Field.tsx";
import { MovementPicker } from "../transactions/MovementPicker.tsx";
import { draftOfShare, goalPath, readShare, readShares, readStages, type ShareDraft } from "./model.ts";

type SheetProps = { open: boolean; onClose: () => void };

/** Creates a goal or edits the one it receives. */
export function GoalSheet({ goal, ...p }: { goal?: Goal } & SheetProps) {
  return (
    <Sheet title={goal ? "Editar objetivo" : "Agregar objetivo"} {...p}>
      <GoalForm goal={goal} onClose={p.onClose} />
    </Sheet>
  );
}

const MONTHS = [1, 2, 3, 4, 5, 6, 9, 12];

function GoalForm({ goal: g, onClose }: { goal: Goal | undefined; onClose: () => void }) {
  const { data: accounts = [] } = useAccounts();
  const { data: list } = useGoals();
  const [id] = useState(newId);
  const [kind, setKind] = useState<GoalKind>(g?.kind ?? "saving");
  const [name, setName] = useState(g?.name ?? "");
  const [currency, setCurrency] = useState<Currency>(g?.currency ?? "COP");
  const [months, setMonths] = useState(g?.months ?? 3);
  const [typed, setTarget] = useState(g ? toInput(g.target) : undefined);
  const [deadline, setDeadline] = useState(g?.deadline ?? "");
  const [stops, setStops] = useState(() => g?.milestones.flatMap((m) => (m.months ? [m.months] : [])) ?? []);
  const [amounts, setAmounts] = useState(() => g?.milestones.flatMap((m) => (m.months ? [] : [toInput(m.amount)])) ?? []);
  const [submitted, setSubmitted] = useState(false);
  const emergency = kind === "emergency";
  const expenses = list?.totals.find((t) => t.currency === currency)?.monthly_expenses ?? null;
  // Until something else is typed, the target is what those months cost.
  const target = typed ?? (emergency && expenses ? toInput(Math.round((expenses * months) / 100) * 100) : "");
  const value = parseAmount(target);
  const shownName = name || (emergency ? "Fondo de emergencia" : "");
  const milestones = emergency ? stops.filter((m) => m < months) : readStages(amounts, value);
  const errors = {
    name: shownName.trim() ? undefined : "Escribe para qué ahorras.",
    target: value ? undefined : "Escribe cuánto necesitas.",
    stages: milestones ? undefined : "Cada etapa es un monto menor que la meta.",
  };
  const currencies = (Object.keys(CURRENCY_NAME) as Currency[]).filter((c) => c === currency || accounts.some((a) => a.currency === c && !a.archived));
  const save = useWrite((d: GoalData) =>
    g ? request<Goal>("PUT", `/goals/${g.id}`, { ...d, version: g.version }) : request<Goal>("POST", "/goals", { ...d, id, currency }),
  );

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (errors.name || errors.target || errors.stages) return;
    save.mutate(
      { name: shownName.trim(), kind, target: value!, months: emergency ? months : null, deadline: deadline || null, milestones },
      {
        onSuccess() {
          onClose();
          notify("Objetivo guardado");
          if (!g) navigate(goalPath(id));
        },
      },
    );
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <fieldset className="segment">
        <legend className="sr-only">Para qué es</legend>
        {(["saving", "emergency"] as const).map((k) => (
          <label key={k}>
            <input type="radio" name="goal-kind" checked={kind === k} onChange={() => setKind(k)} />
            <span>{k === "saving" ? "Una meta" : "Emergencias"}</span>
          </label>
        ))}
      </fieldset>
      <Field label="Nombre" error={submitted ? errors.name : undefined}>
        {(a) => <input {...a} value={shownName} maxLength={60} autoComplete="off" onChange={(e) => setName(e.target.value)} />}
      </Field>
      {!g && currencies.length > 1 && (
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
      {emergency && (
        <Field label="Meses de gastos que cubre" help={expenses ? `Gastas en promedio ${format(expenses, currency)} al mes.` : "Todavía no hay un mes completo de gastos para calcularlo."}>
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
        <Field label="Necesito" error={submitted ? errors.target : undefined}>
          {(a) => <AmountInput {...a} value={target} onChange={setTarget} placeholder="0" />}
        </Field>
        <Field label="Para el (opcional)">
          {(a) => <input {...a} type="date" min="1990-01-01" max="2100-12-31" value={deadline} onChange={(e) => setDeadline(e.target.value)} />}
        </Field>
      </div>
      {emergency ? (
        months > 1 && <MonthStages before={months} chosen={stops} onChange={setStops} />
      ) : (
        <AmountStages texts={amounts} onChange={setAmounts} error={submitted ? errors.stages : undefined} />
      )}
      <SheetFoot error={save.error} pending={save.isPending} label="Guardar objetivo" />
    </form>
  );
}

/** Months of expenses where the emergency fund stops on its way. */
function MonthStages({ before, chosen, onChange }: { before: number; chosen: number[]; onChange: (m: number[]) => void }) {
  const options = [...new Set([...MONTHS, ...chosen])].filter((m) => m < before).sort((a, b) => a - b);
  return (
    <fieldset className="stages">
      <legend>Etapas para llegar a {pluralize(before, "mes", "meses")} (opcional)</legend>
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
function AmountStages({ texts, onChange, error }: { texts: string[]; onChange: (t: string[]) => void; error: string | undefined }) {
  return (
    <fieldset className="stages">
      <legend>Etapas (opcional)</legend>
      {texts.map((t, i) => (
        <div key={i} className="stage">
          <AmountInput aria-label={`Etapa ${i + 1}`} value={t} onChange={(v) => onChange(texts.with(i, v))} placeholder="0" />
          <button type="button" className="button quiet" aria-label={`Quitar la etapa ${i + 1}`} onClick={() => onChange(texts.toSpliced(i, 1))}>
            Quitar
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
          Agregar etapa
        </button>
      )}
    </fieldset>
  );
}

/** Which part of each account is for the goal. */
export function SharesSheet({ goal, accounts, ...p }: { goal: Goal; accounts: GoalAccount[] } & SheetProps) {
  return (
    <Sheet title="Dinero del objetivo" {...p}>
      <SharesForm goal={goal} accounts={accounts} onClose={p.onClose} />
    </Sheet>
  );
}

function SharesForm({ goal: g, accounts, onClose }: { goal: Goal; accounts: GoalAccount[]; onClose: () => void }) {
  const [drafts, setDrafts] = useState<Record<string, ShareDraft>>(() =>
    Object.fromEntries(accounts.map((a) => [a.account_id, draftOfShare(g.places.find((p) => p.account_id === a.account_id)?.share)])),
  );
  const [submitted, setSubmitted] = useState(false);
  const save = useWrite((shares: GoalShare[]) => request<Goal>("PUT", `/goals/${g.id}/shares`, { version: g.version, shares }));

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    const shares = readShares(drafts);
    if (!shares) return;
    save.mutate(shares, {
      onSuccess() {
        onClose();
        notify("Reparto guardado");
      },
    });
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <p className="muted">El dinero se queda en su cuenta. Con un porcentaje, el objetivo crece con ella.</p>
      {accounts.map((a) => {
        const d = drafts[a.account_id] ?? draftOfShare(undefined);
        const change = (c: Partial<ShareDraft>) => setDrafts({ ...drafts, [a.account_id]: { ...d, ...c } });
        const own = g.places.find((p) => p.account_id === a.account_id)?.covered ?? 0;
        return (
          <div key={a.account_id} className="share">
            <Field
              label={a.name}
              help={`Puedes asignar hasta ${format(a.free + own, a.currency)}.`}
              error={submitted && readShare(d) === undefined ? (d.by === "amount" ? "Ese monto no se puede leer." : "Escribe un porcentaje hasta 100.") : undefined}
            >
              {(f) =>
                d.by === "amount" ? (
                  <AmountInput {...f} value={d.text} onChange={(text) => change({ text })} placeholder="0" />
                ) : (
                  <input {...f} value={d.text} inputMode="decimal" autoComplete="off" placeholder="0" onChange={(e) => change({ text: e.target.value })} />
                )
              }
            </Field>
            <select aria-label={`Cómo asignar de ${a.name}`} value={d.by} onChange={(e) => change({ by: e.target.value as ShareDraft["by"], text: "" })}>
              <option value="amount">Monto</option>
              <option value="percent">%</option>
            </select>
          </div>
        );
      })}
      <SheetFoot error={save.error} pending={save.isPending} label="Guardar reparto" />
    </form>
  );
}

const HOW = { new: "Registrar la compra", existing: "Ya la registré", none: "Sin compra" };

/** Ends a goal, with what was bought or without buying anything. */
export function CloseSheet({ goal, ...p }: { goal: Goal } & SheetProps) {
  return (
    <Sheet title={`Terminar ${goal.name}`} {...p}>
      <CloseForm goal={goal} onClose={p.onClose} />
    </Sheet>
  );
}

function CloseForm({ goal: g, onClose }: { goal: Goal; onClose: () => void }) {
  const { data: accounts = [] } = useAccounts();
  const { data: categories = [] } = useCategories();
  const [id] = useState(newId);
  const [how, setHow] = useState<keyof typeof HOW>("new");
  const [amount, setAmount] = useState(toInput(g.saved));
  const [date, setDate] = useState(today);
  const [chosen, setChosen] = useState<string>();
  const [category, setCategory] = useState("");
  const [movement, setMovement] = useState("");
  const [submitted, setSubmitted] = useState(false);
  const payable = accounts.filter((a) => !a.archived && a.currency === g.currency && a.kind !== "loan" && a.kind !== "investment");
  const from = payable.find((a) => a.id === (chosen ?? g.places[0]?.account_id)) ?? payable[0];
  const value = parseAmount(amount);
  const close = useWrite((d: GoalClosingInput) => request<Goal>("PUT", `/goals/${g.id}/closing`, d));
  const undo = useWrite(() => request<Goal>("DELETE", `/goals/${g.id}/closing`));

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if ((how === "new" && (!value || !from)) || (how === "existing" && !movement)) return;
    const purchase: GoalClosingInput["purchase"] =
      how === "none"
        ? null
        : how === "existing"
          ? { source: "existing", transaction_id: movement }
          : {
              source: "new",
              transaction: {
                id, date, kind: "expense", account_id: from!.id, to_account_id: null, amount: value!, to_amount: null, category_id: category || null,
                description: g.name, note: "", tags: [], charges_gmf: from!.charges_gmf,
              },
            };
    close.mutate(
      { date, purchase },
      {
        onSuccess() {
          onClose();
          notify(`${g.name} terminado`, () => undo.mutateAsync(undefined).then(() => notify("Objetivo abierto de nuevo")));
        },
      },
    );
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <Field label="¿Compraste algo con este ahorro?">
        {(a) => (
          <select {...a} value={how} onChange={(e) => setHow(e.target.value as keyof typeof HOW)}>
            {Object.entries(HOW).map(([k, n]) => (
              <option key={k} value={k}>
                {n}
              </option>
            ))}
          </select>
        )}
      </Field>
      {how === "existing" ? (
        <MovementPicker kind="expense" currency={g.currency} value={movement} onChange={(m) => setMovement(m.id)} cards error={submitted && !movement ? "Elige la compra." : undefined} />
      ) : (
        <>
          {how === "new" && (
            <>
              <Field className="large" label="Costó" error={submitted && !value ? "Escribe cuánto costó." : undefined}>
                {(a) => <AmountInput {...a} value={amount} onChange={setAmount} placeholder="0" />}
              </Field>
              <Field label="Pagaste con">
                {(a) => (
                  <select {...a} value={from?.id} onChange={(e) => setChosen(e.target.value)}>
                    {payable.map((x) => (
                      <option key={x.id} value={x.id}>
                        {x.name}
                      </option>
                    ))}
                  </select>
                )}
              </Field>
              <Field label="Categoría">
                {(a) => (
                  <select {...a} value={category} onChange={(e) => setCategory(e.target.value)}>
                    <option value="">Sin categoría</option>
                    <CategoryOptions categories={categories} kind="expense" />
                  </select>
                )}
              </Field>
            </>
          )}
          <PastDate label="Fecha" value={date} onChange={setDate} />
        </>
      )}
      <p className="muted">
        Los <Amount value={g.saved} currency={g.currency} /> que tenía asignados quedan sin objetivo.
      </p>
      <SheetFoot error={close.error} pending={close.isPending} label="Terminar objetivo" />
    </form>
  );
}
