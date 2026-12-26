import { useMemo, useState } from "react";
import { request } from "../infrastructure/http/client.ts";
import { useAccounts } from "../features/accounts/facades/accounts.ts";
import { useWrite } from "../infrastructure/query/write.ts";
import type { Account } from "../api/types/Account";
import type { ProductStatements } from "../api/types/ProductStatements";
import { notify, notifyError } from "../shared/lib/toasts.ts";
import { pluralize } from "../shared/lib/money.ts";
import { shortDate } from "../shared/lib/dates.ts";
import { newId } from "../shared/lib/id.ts";
import { Field } from "../shared/ui/blocks/Field.tsx";
import { PRODUCTS, openingFor, readingFor } from "./model.ts";
import { ReviewReadings } from "./ReviewReadings.tsx";

type Props = { name: string; products: ProductStatements[]; hasNext: boolean; onDone: () => void };

export function ReviewStatements({ name, products, hasNext, onDone }: Props) {
  const { data: accounts = [] } = useAccounts();
  const [targets, setTargets] = useState<Record<string, string>>(() => Object.fromEntries(products.map((p) => [p.product, p.account_id ?? ""])));
  const chosen = Object.values(targets).filter(Boolean);
  const repeated = new Set(chosen).size < chosen.length;
  const readings = useMemo(() => products.flatMap((p) => (targets[p.product] ? [readingFor(p, targets[p.product]!)] : [])), [products, targets]);
  const create = useWrite((p: ProductStatements) =>
    request<Account>("POST", "/accounts", { id: newId(), ...PRODUCTS[p.product], currency: "COP", charges_gmf: false, ...openingFor(p.statements[0]!) }),
  );
  const set = (p: ProductStatements, id: string) => setTargets((d) => ({ ...d, [p.product]: id }));

  return (
    <>
      <section>
        <h2>Extractos</h2>
        <ul>
          {products.map((p) => {
            const last = p.statements.at(-1)!;
            return (
              <li key={p.product} className="imported-account">
                <Field
                  label={PRODUCTS[p.product].name}
                  help={`${pluralize(p.statements.length, "extracto")}, del ${shortDate(p.statements[0]!.from)} al ${shortDate(last.to)}.${
                    p.duplicates ? ` ${pluralize(p.duplicates, "repetido")} no ${p.duplicates === 1 ? "se usa" : "se usan"}.` : ""
                  }`}
                >
                  {(a) => (
                    <select {...a} value={targets[p.product]} onChange={(e) => set(p, e.target.value)}>
                      <option value="">No importar</option>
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
                          notify(`Cuenta ${c.name} creada`);
                        },
                        onError: notifyError,
                      })
                    }
                  >
                    Crear la cuenta {PRODUCTS[p.product].name}
                  </button>
                )}
                {p.gaps.map(([a, b]) => (
                  <p key={a} className="error">
                    Falta un extracto entre el {shortDate(a)} y el {shortDate(b)}.
                  </p>
                ))}
              </li>
            );
          })}
        </ul>
      </section>
      {repeated ? (
        <p className="error" role="alert">
          Dos bancos apuntan a la misma cuenta. Elige una distinta para cada uno.
        </p>
      ) : readings.length ? (
        <ReviewReadings file={name} readings={readings} hasNext={hasNext} onDone={onDone} />
      ) : (
        <p className="muted">Elige o crea la cuenta de cada banco para ver qué entra.</p>
      )}
    </>
  );
}
