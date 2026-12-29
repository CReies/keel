import { useConnection, RECENT } from "../facades/pending.ts";
import { useEffect, useState } from "react";
import { useAccounts } from "../../accounts/facades/accounts.ts";
import { useTransactions } from "../facades/transactions.ts";
import { useCategories } from "../../categories/facades/categories.ts";
import { useWide } from "../../../shared/lib/device/media.ts";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { Loading, Failure } from "../../../shared/ui/blocks/states.tsx";
import { navigate, useSearch } from "../../../shared/lib/route.ts";
import { Waiting } from "./Pending.tsx";
import { describe, exportPath, readFilter, transactionsPath, type FilterChange } from "../model/transactions.ts";
import { useRecordingBeside } from "./useRecording.ts";
import { type Row, Table, ByDay } from "../ui/Rows.tsx";
import { BatchBar } from "./BatchBar.tsx";
import { Filters, SearchBox } from "./Filters.tsx";
import { tr } from "../../../shared/language/tr.ts";

export function Transactions() {
  const search = useSearch();
  const filter = readFilter(search);
  const wide = useWide();
  const { data: accounts = [] } = useAccounts();
  const { data: categories = [] } = useCategories();
  const q = useTransactions(filter);
  const [selected, setSelected] = useState<ReadonlySet<string>>(new Set());
  const [selecting, setSelecting] = useState(false);
  const [filtering, setFiltering] = useState(false);
  const { record, docked, dirty, beside, look, follow, close } = useRecordingBeside();
  const { online } = useConnection();

  useEffect(() => setSelected(new Set()), [search]);

  const rows: Row[] = (q.data?.pages ?? []).flatMap((p) => p.transactions).map((m) => ({ m, v: describe(m, accounts, categories) }));
  const selectedTxs = rows.filter((f) => selected.has(f.m.id)).map((f) => f.m);
  const activeFilters = Object.keys(filter).filter((k) => k !== "text" && k !== "direct").length;

  const applyFilter = (change: FilterChange) =>
    navigate(transactionsPath({ ...filter, direct: filter.direct ? "true" : "", ...change }), { replace: true });
  const toggle = (id: string) =>
    setSelected((s) => {
      const n = new Set(s);
      if (!n.delete(id)) n.add(id);
      return n;
    });
  const finish = () => {
    // It may be gone.
    if (beside && selected.has(beside.id) && !dirty) close();
    setSelected(new Set());
    setSelecting(false);
  };

  // What is open beside the list is what the list has.
  const listed = beside && rows.find((r) => r.m.id === beside.id)?.m;
  useEffect(() => {
    if (listed) follow(listed);
  }, [listed, follow]);

  // It is asked to Keel and not to this device, which only keeps the most recent ones.
  const exportLink = online && rows.length > 0 && (
    <a className="button quiet" href={exportPath(filter)} download>
      {tr("Exportar a CSV")}
    </a>
  );

  const list = wide ? (
    <Table
      rows={rows}
      selected={selected}
      toggle={toggle}
      toggleAll={() => setSelected(selectedTxs.length === rows.length ? new Set() : new Set(rows.map((f) => f.m.id)))}
      open={beside?.id}
      onOpen={record}
      onLook={docked ? look : undefined}
    />
  ) : (
    <ByDay rows={rows} selected={selected} selecting={selecting} toggle={toggle} onOpen={record} />
  );

  return (
    <>
      <header className="head">
        <h1>{tr("Movimientos")}</h1>
        {!wide && rows.length > 0 && (
          <button type="button" className="button quiet" onClick={() => (selecting ? finish() : setSelecting(true))}>
            {selecting ? tr("Cancelar") : tr("Seleccionar")}
          </button>
        )}
      </header>

      <search className="filters">
        <SearchBox value={filter.text ?? ""} onChange={(text) => applyFilter({ text })} />
        {wide ? (
          <Filters filter={filter} applyFilter={applyFilter} />
        ) : (
          <button type="button" className="button" onClick={() => setFiltering(true)}>
            {tr("Filtros{value}", { value: activeFilters ? ` (${activeFilters})` : "" })}
          </button>
        )}
        {activeFilters + (filter.text ? 1 : 0) > 0 && (
          <button type="button" className="button quiet" onClick={() => navigate("/movimientos", { replace: true })}>
            {tr("Quitar filtros")}
          </button>
        )}
        {wide && exportLink}
      </search>

      {(selectedTxs.length > 0 || selecting) && <BatchBar selectedTxs={selectedTxs} onDone={finish} />}

      <Waiting listed={new Set(rows.map((f) => f.m.id))} />
      {!online && <p className="muted">{tr("Sin conexión solo están tus {RECENT} movimientos más recientes.", { RECENT })}</p>}

      {q.isPending ? (
        <Loading />
      ) : q.isError ? (
        <Failure error={q.error} onRetry={() => void q.refetch()} />
      ) : rows.length ? (
        <>
          {list}
          {q.hasNextPage && (
            <button type="button" className="button more" disabled={q.isFetchingNextPage} onClick={() => void q.fetchNextPage()}>
              {q.isFetchingNextPage ? tr("Cargando…") : tr("Ver más movimientos")}
            </button>
          )}
        </>
      ) : (
        <div className="empty">
          {search ? (
            <p>{tr("Ningún movimiento coincide con estos filtros.")}</p>
          ) : (
            <>
              <p>{tr("Aún no hay movimientos.")}</p>
              <button type="button" className="button strong" onClick={() => record()}>
                {tr("Registrar el primero")}
              </button>
            </>
          )}
        </div>
      )}

      <Sheet title={tr("Filtros")} open={filtering} onClose={() => setFiltering(false)}>
        <div className="form">
          <Filters filter={filter} applyFilter={applyFilter} />
          <button type="button" className="button strong" onClick={() => setFiltering(false)}>
            {tr("Ver movimientos")}
          </button>
          {exportLink}
        </div>
      </Sheet>
    </>
  );
}
