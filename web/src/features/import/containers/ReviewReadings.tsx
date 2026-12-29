import { useReadings } from "../facades/review.ts";
import { useMemo, useState } from "react";
import { messageOf } from "../../../shared/lib/errors.ts";
import { useAccounts } from "../../accounts/facades/accounts.ts";
import type { Reading } from "../../../api/types/import/Reading";
import type { ReadingResult } from "../../../api/types/import/ReadingResult";
import { Loading, Failure } from "../../../shared/ui/blocks/states.tsx";
import { ROW_GROUPS } from "../model/statements.ts";
import { MatchedWith } from "./MatchedWith.tsx";
import { Comparisons, List, ImportFooter, ImportResult, RowLine } from "../ui/Review.tsx";
import { tr } from "../../../shared/language/tr.ts";

type Decision = Record<string, { skip: number[]; separate: number[] }>;
type Props = { file: string; readings: Reading[]; hasNext: boolean; onImport?: () => Promise<unknown>; onDone: () => void };

/** Preview and confirmation of rows read from statements or a CSV. */
export function ReviewReadings({ file, readings, hasNext, onImport, onDone }: Props) {
  const [decision, setDecision] = useState<Decision>({});
  const { data: accounts = [] } = useAccounts();
  const body = useMemo(() => ({ file, readings: readings.map((l) => ({ ...l, ...decision[l.account_id] })) }), [file, readings, decision]);
  const { q, importMutation } = useReadings(body, onImport);
  const account = (id: string) => accounts.find((x) => x.id === id);
  const countNew = (l: ReadingResult[]) => l.reduce((a, x) => a + x.rows.filter((f) => f.status === "new").length, 0);

  if (importMutation.data) {
    return (
      <ImportResult
        created={countNew(importMutation.data)}
        hasNext={hasNext}
        onDone={onDone}
        accounts={importMutation.data.map((l) => ({
          account_id: l.account_id,
          name: account(l.account_id)?.name ?? "",
          kind: account(l.account_id)?.kind,
          currency: account(l.account_id)?.currency,
          comparisons: l.comparisons,
        }))}
      />
    );
  }
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;

  function decide(account_id: string, i: number, field: "skip" | "separate", set: boolean) {
    setDecision((d) => {
      const current = d[account_id] ?? { skip: [], separate: [] };
      const rest = current[field].filter((x) => x !== i);
      return { ...d, [account_id]: { ...current, [field]: set ? [...rest, i] : rest } };
    });
  }

  return (
    <div className="review" aria-busy={q.isFetching}>
      {q.data.map((l) => (
        <section key={l.account_id} className="imported-account">
          <h3>{account(l.account_id)?.name}</h3>
          <Comparisons list={l.comparisons} currency={account(l.account_id)?.currency} />
          {ROW_GROUPS.map(({ status, title }) => {
            const own = l.rows.map((f, i) => ({ f, i })).filter((x) => x.f.status === status);
            return (
              <List key={status} title={`${title} (${own.length})`} items={own} open={status === "new" && own.length <= 20}>
                {({ f, i }) => (
                  <li key={i} className="row">
                    <RowLine row={f.row} currency={account(l.account_id)?.currency}>
                      <MatchedWith f={f} />
                    </RowLine>
                    {status === "new" && (
                      <button type="button" className="button quiet" onClick={() => decide(l.account_id, i, "skip", true)}>
                        {tr("Omitir")}
                      </button>
                    )}
                    {status === "skipped" && f.row.amount !== 0 && (
                      <button type="button" className="button quiet" onClick={() => decide(l.account_id, i, "skip", false)}>
                        {tr("Incluir")}
                      </button>
                    )}
                    {(status === "matches" || status === "transfer") && (
                      <button type="button" className="button quiet" onClick={() => decide(l.account_id, i, "separate", true)}>
                        {tr("Es otro")}
                      </button>
                    )}
                  </li>
                )}
              </List>
            );
          })}
        </section>
      ))}
      <ImportFooter
        included={countNew(q.data)}
        busy={importMutation.isPending || q.isPlaceholderData}
        error={importMutation.isError ? messageOf(importMutation.error) : undefined}
        onImport={() => importMutation.mutate()}
      />
    </div>
  );
}
