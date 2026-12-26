import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useMemo, useState } from "react";
import { messageOf } from "../shared/lib/errors.ts";
import { request } from "../infrastructure/http/client.ts";
import { useCategories } from "../features/categories/facades/categories.ts";
import { useAccounts } from "../features/accounts/facades/accounts.ts";
import type { RowStatus } from "../api/types/RowStatus";
import type { ReadRow } from "../api/types/ReadRow";
import type { Reading } from "../api/types/Reading";
import type { ReadingResult } from "../api/types/ReadingResult";
import { shortDate } from "../shared/lib/dates.ts";
import { newId } from "../shared/lib/id.ts";
import { Loading, Failure } from "../shared/ui/blocks/states.tsx";
import { Amount } from "../shared/ui/elements/Amount.tsx";
import { describe } from "../features/transactions/model/transactions.ts";
import { Comparisons, List, ImportFooter, ImportResult, RowLine } from "./ui.tsx";

const GROUPS: { status: RowStatus; title: string }[] = [
  { status: "new", title: "Nuevos" },
  { status: "matches", title: "Ya los registraste, se verifican" },
  { status: "transfer", title: "Se unen como transferencia" },
  { status: "skipped", title: "No entran" },
  { status: "already_imported", title: "Ya estaban" },
];

type Decision = Record<string, { skip: number[]; separate: number[] }>;
type Props = { file: string; readings: Reading[]; hasNext: boolean; onImport?: () => Promise<unknown>; onDone: () => void };

/** Preview and confirmation of rows read from statements or a CSV. */
export function ReviewReadings({ file, readings, hasNext, onImport, onDone }: Props) {
  const [key] = useState(newId);
  const [decision, setDecision] = useState<Decision>({});
  const { data: accounts = [] } = useAccounts();
  const c = useQueryClient();
  const body = useMemo(() => ({ file, readings: readings.map((l) => ({ ...l, ...decision[l.account_id] })) }), [file, readings, decision]);
  const q = useQuery({
    queryKey: ["preview", key, body],
    queryFn: () => request<ReadingResult[]>("POST", "/imports/reading/preview", body),
    placeholderData: keepPreviousData,
    staleTime: Infinity,
    gcTime: 0,
    retry: false,
  });
  const importMutation = useMutation({
    async mutationFn() {
      await onImport?.();
      return request<ReadingResult[]>("POST", "/imports/reading", body);
    },
    onSuccess: () => c.invalidateQueries({ predicate: (x) => x.queryKey[0] !== "preview" }),
  });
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
          {GROUPS.map(({ status, title }) => {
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
                        Omitir
                      </button>
                    )}
                    {status === "skipped" && f.row.amount !== 0 && (
                      <button type="button" className="button quiet" onClick={() => decide(l.account_id, i, "skip", false)}>
                        Incluir
                      </button>
                    )}
                    {(status === "matches" || status === "transfer") && (
                      <button type="button" className="button quiet" onClick={() => decide(l.account_id, i, "separate", true)}>
                        Es otro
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

/** Which Keel transaction the row joins. */
function MatchedWith({ f }: { f: ReadRow }) {
  const { data: accounts = [] } = useAccounts();
  const { data: categories = [] } = useCategories();
  if (!f.transaction || (f.status !== "matches" && f.status !== "transfer")) return null;
  const v = describe(f.transaction, accounts, categories);
  return (
    <>
      , con {v.title}
      {f.status === "transfer" && `, ${v.account}`}
      {f.transaction.date !== f.row.date && ` del ${shortDate(f.transaction.date)}`}
      {f.status === "matches" && Math.abs(v.amount) !== Math.abs(f.row.amount) && (
        <>
          {" "}por <Amount value={v.amount} currency={v.currency} />
        </>
      )}
    </>
  );
}
