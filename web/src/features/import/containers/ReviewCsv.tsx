import { useCsvPreview, saveTemplate } from "../facades/review.ts";
import { useMemo, useState } from "react";
import { useAccounts } from "../../accounts/facades/accounts.ts";
import type { IgnoreReason } from "../../../api/types/import/IgnoreReason";
import type { Decimal } from "../../../api/types/import/Decimal";
import type { DateFormat } from "../../../api/types/import/DateFormat";
import type { Reading } from "../../../api/types/import/Reading";
import type { CsvOptions } from "../../../api/types/import/CsvOptions";
import { pluralize } from "../../../shared/lib/money/money.ts";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { Loading, Failure } from "../../../shared/ui/blocks/states.tsx";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { ReviewReadings } from "./ReviewReadings.tsx";
import { tr } from "../../../shared/language/tr.ts";

const FORMATS: Record<DateFormat, string> = { dmy: tr("Día, mes, año"), mdy: tr("Mes, día, año"), ymd: tr("Año, mes, día") };
const DECIMALS: Record<Decimal, string> = { comma: "1.234,50", dot: "1,234.50" };
const IGNORED: Record<IgnoreReason, string> = {
  date: tr("La fecha no se entiende."),
  amount: tr("El monto no se entiende."),
  zero_amount: tr("El monto es cero."),
};
type AmountLayout = "single" | "inverted" | "split";

type Props = { name: string; text: string; hasNext: boolean; onDone: () => void };

export function ReviewCsv({ name, text, hasNext, onDone }: Props) {
  const [options, setOptions] = useState<CsvOptions | null>(null);
  const [account, setAccount] = useState("");
  const [template, setTemplate] = useState("");
  const { data: accounts = [] } = useAccounts();
  const q = useCsvPreview(text, options);
  const d = q.data;
  const readings = useMemo<Reading[]>(() => {
    if (!account || !d?.rows.length) return [];
    const to = d.rows.reduce((a, f) => (f.date > a ? f.date : a), "");
    return [{ account_id: account, product: null, rows: d.rows, cutoffs: d.final_balance === null ? [] : [{ to, balance: d.final_balance }], skip: [], separate: [] }];
  }, [account, d]);

  if (q.isPending) return <Loading />;
  if (q.isError || !d) return <Failure error={q.error} onRetry={() => (options ? setOptions(null) : void q.refetch())} />;
  if (!accounts.length) {
    return (
      <div className="empty">
        <p>{tr("Para importar un CSV necesitas la cuenta a la que pertenece.")}</p>
        <Link className="button strong" href="/cuentas">
          {tr("Agregar cuenta")}
        </Link>
      </div>
    );
  }
  const o = d.options;
  const headers = d.headers.map((t, i) => t || tr("Columna {value}", { value: i + 1 }));
  const update = (c: Partial<CsvOptions>) => setOptions({ ...o, ...c });
  const layout: AmountLayout = o.amount.layout === "split" ? "split" : o.amount.invert ? "inverted" : "single";
  const [first, second] = o.amount.layout === "split" ? [o.amount.outflow, o.amount.inflow] : [o.amount.column, o.amount.column];
  const setLayout = (k: AmountLayout) =>
    update({ amount: k === "split" ? { layout: "split", outflow: first, inflow: second } : { layout: "single", column: first, invert: k === "inverted" } });
  const column = (label: string, value: number | null, set: (n: number | null) => void, optional = false) => (
    <Field label={label}>
      {(a) => (
        <select {...a} value={value ?? ""} onChange={(e) => set(e.target.value === "" ? null : Number(e.target.value))}>
          {optional && <option value="">{tr("Ninguna")}</option>}
          {headers.map((t, i) => (
            <option key={i} value={i}>
              {t}
            </option>
          ))}
        </select>
      )}
    </Field>
  );

  return (
    <>
      <section className="columns" aria-busy={q.isFetching}>
        <h2>{name}</h2>
        <Field label={tr("Cuenta")} className="csv-account">
          {(a) => (
            <select {...a} value={account} onChange={(e) => setAccount(e.target.value)}>
              <option value="">{tr("Elige la cuenta")}</option>
              {accounts.filter((c) => !c.archived && c.kind !== "loan").map((c) => (
                <option key={c.id} value={c.id}>
                  {c.name}
                </option>
              ))}
            </select>
          )}
        </Field>
        <Sample headers={headers} rows={d.sample} />
        <p className="muted">{d.template ? tr("Columnas de la plantilla {template}.", { template: d.template }) : tr("Keel dedujo las columnas. Revísalas.")}</p>
        <div className="csv-options">
          {column(tr("Fecha"), o.date, (n) => n !== null && update({ date: n }))}
          <Field label={tr("Orden de la fecha")}>
            {(a) => (
              <select {...a} value={o.date_format} onChange={(e) => update({ date_format: e.target.value as DateFormat })}>
                {Object.entries(FORMATS).map(([k, n]) => (
                  <option key={k} value={k}>
                    {n}
                  </option>
                ))}
              </select>
            )}
          </Field>
          {column(tr("Descripción"), o.description, (n) => update({ description: n }), true)}
          <Field label={tr("Los montos vienen")}>
            {(a) => (
              <select {...a} value={layout} onChange={(e) => setLayout(e.target.value as AmountLayout)}>
                <option value="single">{tr("Con signo: menos es gasto")}</option>
                <option value="inverted">{tr("Con signo: más es gasto")}</option>
                <option value="split">{tr("En dos columnas")}</option>
              </select>
            )}
          </Field>
          {o.amount.layout === "split" ? (
            <>
              {column(tr("Sale"), o.amount.outflow, (n) => n !== null && update({ amount: { layout: "split", outflow: n, inflow: second } }))}
              {column(tr("Entra"), o.amount.inflow, (n) => n !== null && update({ amount: { layout: "split", outflow: first, inflow: n } }))}
            </>
          ) : (
            column(tr("Monto"), first, (n) => n !== null && update({ amount: { layout: "single", column: n, invert: layout === "inverted" } }))
          )}
          {column(tr("Saldo"), o.balance, (n) => update({ balance: n }), true)}
          <Field label={tr("Los números se escriben")}>
            {(a) => (
              <select {...a} value={o.decimal} onChange={(e) => update({ decimal: e.target.value as Decimal })}>
                {Object.entries(DECIMALS).map(([k, n]) => (
                  <option key={k} value={k}>
                    {n}
                  </option>
                ))}
              </select>
            )}
          </Field>
        </div>
        <Field label={tr("Guardar estas columnas como")} help={tr("La próxima vez, un archivo con los mismos títulos se lee solo.")} className="csv-account">
          {(a) => <input {...a} value={template} maxLength={60} autoComplete="off" placeholder={d.template ?? tr("Nombre del banco")} onChange={(e) => setTemplate(e.target.value)} />}
        </Field>
        {d.ignored.length > 0 && (
          <details>
            <summary>{d.ignored.length === 1 ? tr("1 fila no se puede leer") : tr("{length} filas no se pueden leer", { length: d.ignored.length })}</summary>
            <ul className="muted">
              {d.ignored.slice(0, 50).map((i) => (
                <li key={i.line}>
                  {tr("Fila {line}: {value}", { line: i.line, value: IGNORED[i.reason] })}
                </li>
              ))}
            </ul>
          </details>
        )}
      </section>
      {readings.length ? (
        <ReviewReadings
          file={name}
          readings={readings}
          hasNext={hasNext}
          onImport={async () => {
            if (template.trim()) await saveTemplate(template, d.headers, o);
          }}
          onDone={onDone}
        />
      ) : (
        <p className="muted">{d.rows.length ? tr("{count} por importar. Elige la cuenta para seguir.", { count: pluralize(d.rows.length, "movimiento") }) : tr("Ninguna fila se puede leer con estas columnas.")}</p>
      )}
    </>
  );
}

function Sample({ headers, rows }: { headers: string[]; rows: string[][] }) {
  return (
    <section className="sample" aria-label={tr("Primeras filas del archivo")} tabIndex={0}>
      <table>
        <thead>
          <tr>
            {headers.map((t, i) => (
              <th key={i} scope="col">
                {t}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {rows.map((f, i) => (
            <tr key={i}>
              {headers.map((_, j) => (
                <td key={j}>{f[j]}</td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}
