import type { FrequencyUnit } from "../../../../api/types/schedules/FrequencyUnit";
import { Field } from "../../../../shared/ui/blocks/Field.tsx";
import { everyLabel, monthEndQuestion, UNIT_NAME, type DatesDraft } from "../../model/schedules.ts";
import { tr } from "../../../../shared/language/tr.ts";

type Props = {
  dates: DatesDraft;
  onChange: (d: DatesDraft) => void;
  /** What the next date is called. */
  next: string;
  /** The first one. A schedule that already exists may have a date waiting. */
  min: string | undefined;
  error: string | undefined;
};

/** How often it happens and when it is the next time. */
export function RecurrenceFields({ dates, onChange, next, min, error }: Props) {
  const change = (c: Partial<DatesDraft>) => onChange({ ...dates, ...c });
  const label = everyLabel(dates.unit);
  const question = monthEndQuestion(dates.unit, dates.start);
  return (
    <>
      <div className="pair">
        <Field label={tr("Se repite")}>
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
          <Field label={label} error={error}>
            {(a) => <input {...a} value={dates.every} inputMode="numeric" maxLength={3} autoComplete="off" onChange={(e) => change({ every: e.target.value })} />}
          </Field>
        )}
      </div>
      <Field label={next}>
        {(a) => <input {...a} type="date" min={min} max="2100-12-31" value={dates.start} onChange={(e) => e.target.value && change({ start: e.target.value })} />}
      </Field>
      {question && (
        <label className="check">
          <input type="checkbox" checked={dates.monthEnd} onChange={(e) => change({ monthEnd: e.target.checked })} />
          {question}
        </label>
      )}
    </>
  );
}

export const LastDay = ({ dates, onChange, error }: Pick<Props, "dates" | "onChange" | "error">) => (
  <details open={Boolean(dates.until)}>
    <summary>{tr("Tiene fecha final")}</summary>
    <Field label={tr("Último día")} help={tr("Vacío si no termina.")} error={error}>
      {(a) => <input {...a} type="date" min={dates.start} max="2100-12-31" value={dates.until} onChange={(e) => onChange({ ...dates, until: e.target.value })} />}
    </Field>
  </details>
);
