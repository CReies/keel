import { useState } from "react";
import type { AssetView } from "../../../api/types/investments/AssetView";
import type { PlatformStatements } from "../../../api/types/import/PlatformStatements";
import { shortDate } from "../../../shared/lib/dates.ts";
import { useDebounced } from "../../../shared/lib/debounce.ts";
import { newId } from "../../../shared/lib/id.ts";
import { pluralize } from "../../../shared/lib/money/money.ts";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { useAccounts } from "../../accounts/facades/accounts.ts";
import { useInvestments } from "../../investments/facades/investments.ts";
import { assetFor, draftOf, NEW, newIdsOf, readingOf, type PlatformDraft } from "../model/platforms.ts";
import { ReviewOperations } from "./ReviewOperations.tsx";
import { tr } from "../../../shared/language/tr.ts";

type Props = { platform: PlatformStatements; hasNext: boolean; onDone: () => void };

/** The statements of a platform: whose they are, and what enters. */
export function ReviewPlatform({ platform: p, hasNext, onDone }: Props) {
  const { data: accounts = [] } = useAccounts();
  const { data: portfolio } = useInvestments();
  const [draft, setDraft] = useState(() => draftOf(p));
  const [ids] = useState(() => newIdsOf(p, newId));
  const change = (fields: Partial<PlatformDraft>) => setDraft((d) => ({ ...d, ...fields }));
  const held = portfolio?.accounts.find((a) => a.id === draft.account)?.assets ?? [];
  const name = useDebounced(draft.name, 400);
  const options = accounts.filter((a) => a.kind === "investment" && a.currency === p.currency && !a.archived);
  const last = p.statements.at(-1)!;
  return (
    <>
      <section>
        <h2>{p.name}</h2>
        <div className="imported-account">
          <Field
            label={tr("Cuenta de inversión")}
            help={[tr("{count}, del {date} al {date2}.", { count: pluralize(p.statements.length, "extracto"), date: shortDate(p.statements[0]!.from), date2: shortDate(last.to) }), p.duplicates && tr("Repetidos: {count}.", { count: p.duplicates })].filter(Boolean).join(" ")}
          >
            {(a) => (
              <select {...a} value={draft.account} onChange={(e) => change({ account: e.target.value, assets: {} })}>
                {options.map((o) => (
                  <option key={o.id} value={o.id}>
                    {o.name}
                  </option>
                ))}
                <option value={NEW}>{tr("Crear una cuenta")}</option>
              </select>
            )}
          </Field>
          {draft.account === NEW && (
            <Field label={tr("Nombre de la cuenta")} error={draft.name.trim() ? undefined : tr("Escribe un nombre.")}>
              {(a) => <input {...a} value={draft.name} maxLength={60} autoComplete="off" onChange={(e) => change({ name: e.target.value })} />}
            </Field>
          )}
          {p.gaps.map(([a, b]) => (
            <p key={a} className="error">
              {tr("Falta un extracto entre el {date} y el {date2}.", { date: shortDate(a), date2: shortDate(b) })}
            </p>
          ))}
          {held.length > 0 && <Assets platform={p} draft={draft} held={held} onChange={(assets) => change({ assets })} />}
        </div>
      </section>
      {draft.account === NEW && !name.trim() ? null : (
        <ReviewOperations platform={p} body={readingOf(p, { ...draft, name }, held, ids)} draft={draft} onChange={change} hasNext={hasNext} onDone={onDone} />
      )}
    </>
  );
}

type AssetsProps = { platform: PlatformStatements; draft: PlatformDraft; held: AssetView[]; onChange: (assets: Record<string, string>) => void };

/** Which one of Keel is each one of the platform. They can be called different. */
const Assets = ({ platform: p, draft, held, onChange }: AssetsProps) => (
  <details>
    <summary>{tr("Tus inversiones ({length})", { length: p.assets.length })}</summary>
    {p.assets.map((x) => (
      <Field key={x.code} label={x.name} help={x.code === x.name ? undefined : tr("En la plataforma, {code}.", { code: x.code })}>
        {(a) => (
          <select {...a} value={assetFor(p, draft, held, x.code)} onChange={(e) => onChange({ ...draft.assets, [x.code]: e.target.value })}>
            {held.map((h) => (
              <option key={h.id} value={h.id}>
                {h.name}
              </option>
            ))}
            <option value={NEW}>{tr("Crearla")}</option>
          </select>
        )}
      </Field>
    ))}
  </details>
);
