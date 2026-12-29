import { useStatementAccount } from "../facades/review.ts";
import { useMemo, useState } from "react";
import { useAccounts } from "../../accounts/facades/accounts.ts";
import type { ProductStatements } from "../../../api/types/import/ProductStatements";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { pluralize } from "../../../shared/lib/money/money.ts";
import { shortDate } from "../../../shared/lib/dates.ts";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { readingFor } from "../model/statements.ts";
import { ReviewReadings } from "./ReviewReadings.tsx";
import { tr } from "../../../shared/language/tr.ts";

type Props = { name: string; products: ProductStatements[]; hasNext: boolean; onDone: () => void };

export function ReviewStatements({ name, products, hasNext, onDone }: Props) {
  const { data: accounts = [] } = useAccounts();
  const [targets, setTargets] = useState<Record<string, string>>(() => Object.fromEntries(products.map((p) => [p.product, p.account_id ?? ""])));
  const chosen = Object.values(targets).filter(Boolean);
  const repeated = new Set(chosen).size < chosen.length;
  const readings = useMemo(() => products.flatMap((p) => (targets[p.product] ? [readingFor(p, targets[p.product]!)] : [])), [products, targets]);
  const create = useStatementAccount();
  const set = (p: ProductStatements, id: string) => setTargets((d) => ({ ...d, [p.product]: id }));

  return (
    <>
      <section>
        <h2>{tr("Extractos")}</h2>
        <ul>
          {products.map((p) => {
            const last = p.statements.at(-1)!;
            return (
              <li key={p.product} className="imported-account">
                <Field
                  label={p.name}
                  help={[tr("{count}, del {date} al {date2}.", { count: pluralize(p.statements.length, "extracto"), date: shortDate(p.statements[0]!.from), date2: shortDate(last.to) }), p.duplicates && tr("Repetidos: {count}.", { count: p.duplicates })].filter(Boolean).join(" ")}
                >
                  {(a) => (
                    <select {...a} value={targets[p.product]} onChange={(e) => set(p, e.target.value)}>
                      <option value="">{tr("No importar")}</option>
                      {accounts.filter((c) => c.kind !== "loan").map((c) => (
                        <option key={c.id} value={c.id}>
                          {c.name}
                        </option>
                      ))}
                    </select>
                  )}
                </Field>
                {!targets[p.product] && (
                  <button
                    type="button"
                    className="button"
                    disabled={create.isPending}
                    onClick={() =>
                      create.mutate(p, {
                        onSuccess(c) {
                          set(p, c.id);
                          notify(tr("Cuenta {name} creada", { name: c.name }));
                        },
                        onError: notifyError,
                      })
                    }
                  >
                    {tr("Crear la cuenta {name}", { name: p.name })}
                  </button>
                )}
                {p.gaps.map(([a, b]) => (
                  <p key={a} className="error">
                    {tr("Falta un extracto entre el {date} y el {date2}.", { date: shortDate(a), date2: shortDate(b) })}
                  </p>
                ))}
              </li>
            );
          })}
        </ul>
      </section>
      {repeated ? (
        <p className="error" role="alert">
          {tr("Dos bancos apuntan a la misma cuenta. Elige una distinta para cada uno.")}
        </p>
      ) : readings.length ? (
        <ReviewReadings file={name} readings={readings} hasNext={hasNext} onDone={onDone} />
      ) : (
        <p className="muted">{tr("Elige o crea la cuenta de cada banco para ver qué entra.")}</p>
      )}
    </>
  );
}
