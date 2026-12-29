import { Fragment } from "react";
import type { PlatformReading } from "../../../api/types/investments/PlatformReading";
import type { PlatformResult } from "../../../api/types/investments/PlatformResult";
import type { PlatformStatements } from "../../../api/types/import/PlatformStatements";
import { messageOf } from "../../../shared/lib/errors.ts";
import { Failure, Loading } from "../../../shared/ui/blocks/states.tsx";
import { usePlatform } from "../facades/review.ts";
import { enters, OPERATION_GROUPS, type PlatformDraft } from "../model/platforms.ts";
import { ROW_GROUPS } from "../model/statements.ts";
import { OperationLine, UnitsCompared } from "../ui/Platform.tsx";
import { Comparisons, ImportFooter, ImportResult, List, RowLine } from "../ui/Review.tsx";
import { MatchedWith } from "./MatchedWith.tsx";
import { tr } from "../../../shared/language/tr.ts";

type Props = { platform: PlatformStatements; body: PlatformReading; draft: PlatformDraft; onChange: (d: Partial<PlatformDraft>) => void; hasNext: boolean; onDone: () => void };

const WHO = tr("la plataforma");
const toggled = (list: number[], i: number) => (list.includes(i) ? list.filter((x) => x !== i) : [...list, i]);

/** Preview and confirmation of what a platform says that happened. */
export function ReviewOperations({ platform: p, body, draft, onChange, hasNext, onDone }: Props) {
  const { q, importMutation } = usePlatform(body);
  const saved = importMutation.data;
  if (saved) {
    const account = { account_id: saved.account_id, name: body.place.name ?? p.name, kind: "investment" as const, currency: p.currency, comparisons: saved.comparisons, who: WHO, note: <UnitsCompared list={saved.units} /> };
    return <ImportResult created={enters(saved)} hasNext={hasNext} onDone={onDone} accounts={[account]} />;
  }
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  return (
    <div className="review" aria-busy={q.isFetching}>
      <section className="imported-account">
        <Comparisons list={q.data.comparisons} currency={p.currency} who={WHO} />
        <UnitsCompared list={q.data.units} />
        <Operations platform={p} list={q.data.operations} onToggle={(i) => onChange({ skipOperations: toggled(draft.skipOperations, i) })} />
        <Cash
          platform={p}
          list={q.data.cash}
          onToggle={(i) => onChange({ skipCash: toggled(draft.skipCash, i) })}
          onSeparate={(i) => onChange({ separateCash: toggled(draft.separateCash, i) })}
        />
      </section>
      <ImportFooter included={enters(q.data)} busy={importMutation.isPending || q.isPlaceholderData} error={importMutation.isError ? messageOf(importMutation.error) : undefined} onImport={() => importMutation.mutate()} />
    </div>
  );
}

function Operations({ platform: p, list, onToggle }: { platform: PlatformStatements; list: PlatformResult["operations"]; onToggle: (i: number) => void }) {
  const assetOf = (code: string) => p.assets.find((a) => a.code === code);
  return OPERATION_GROUPS.map(({ status, title }) => {
    const own = list.map((o, i) => ({ o, i })).filter((x) => x.o.status === status);
    const missing = status === "missing_units";
    return (
      <Fragment key={status}>
        {missing && own.length > 0 && <p className="error">{tr("Vendes más de lo que Keel sabe que tenías. Importa también los extractos de antes, o registra esas compras.")}</p>}
        <List title={`${title} (${own.length})`} items={own} open={missing || (status === "new" && own.length <= 20)}>
          {({ o, i }) => (
            <li key={i} className="row">
              <OperationLine o={o.operation} name={assetOf(o.operation.asset)?.name ?? o.operation.asset} kind={assetOf(o.operation.asset)?.kind ?? "stock"} currency={p.currency} />
              {(status === "new" || status === "skipped") && <Choose skipped={status === "skipped"} onClick={() => onToggle(i)} />}
            </li>
          )}
        </List>
      </Fragment>
    );
  });
}

type CashProps = { platform: PlatformStatements; list: PlatformResult["cash"]; onToggle: (i: number) => void; onSeparate: (i: number) => void };

function Cash({ platform: p, list, onToggle, onSeparate }: CashProps) {
  return ROW_GROUPS.map(({ status, title }) => {
    const own = list.map((f, i) => ({ f, i })).filter((x) => x.f.status === status);
    return (
      <List key={status} title={tr("Efectivo. {title} ({length})", { title, length: own.length })} items={own} open={status === "new" && own.length <= 20}>
        {({ f, i }) => (
          <li key={i} className="row">
            <RowLine row={f.row} currency={p.currency}>
              <MatchedWith f={f} />
            </RowLine>
            {(status === "new" || status === "skipped") && <Choose skipped={status === "skipped"} onClick={() => onToggle(i)} />}
            {(status === "matches" || status === "transfer") && (
              <button type="button" className="button quiet" onClick={() => onSeparate(i)}>
                {tr("Es otro")}
              </button>
            )}
          </li>
        )}
      </List>
    );
  });
}

const Choose = ({ skipped, onClick }: { skipped: boolean; onClick: () => void }) => (
  <button type="button" className="button quiet" onClick={onClick}>
    {skipped ? tr("Incluir") : tr("Omitir")}
  </button>
);
