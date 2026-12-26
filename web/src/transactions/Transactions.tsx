import { pluralize } from "../shared/lib/money.ts";
import { useDeferredValue, useEffect, useId, useState } from "react";
import { applyBatch, restore } from "../features/transactions/services/transactions.ts";
import { useAccounts } from "../features/accounts/facades/accounts.ts";
import { useTransactions, useSuggestions } from "../features/transactions/facades/transactions.ts";
import { useCategories } from "../features/categories/facades/categories.ts";
import { useWrite } from "../infrastructure/query/write.ts";
import type { BatchChange } from "../api/types/BatchChange";
import type { Transaction } from "../api/types/Transaction";
import { useWide } from "../shared/lib/media.ts";
import { notify, notifyError } from "../shared/lib/toasts.ts";
import { shortDate, today, dayName } from "../shared/lib/dates.ts";
import { Sheet } from "../shared/ui/layouts/Sheet.tsx";
import { Field } from "../shared/ui/blocks/Field.tsx";
import { Loading, Failure } from "../shared/ui/blocks/states.tsx";
import { Amount } from "../shared/ui/elements/Amount.tsx";
import { CategoryOptions } from "../shared/ui/blocks/CategoryOptions.tsx";
import { navigate, useSearch } from "../shared/lib/route.ts";
import { useConnection } from "../infrastructure/offline/connection.ts";
import { RECENT } from "../infrastructure/storage/saved.ts";
import { Waiting } from "../offline/ui.tsx";
import { KIND_NAME, describe, exportPath, readFilter, transactionsPath, type FilterChange, type View } from "./model.ts";
import { useRecord } from "./RecordSheet.tsx";

interface Row {
  m: Transaction;
  v: View;
}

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
  const record = useRecord();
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
    setSelected(new Set());
    setSelecting(false);
  };

  // It is asked to Keel and not to this device, which only keeps the most recent ones.
  const exportLink = online && rows.length > 0 && (
    <a className="button quiet" href={exportPath(filter)} download>
      Exportar a CSV
    </a>
  );

  const list = wide ? (
    <Table
      rows={rows}
      selected={selected}
      toggle={toggle}
      toggleAll={() => setSelected(selectedTxs.length === rows.length ? new Set() : new Set(rows.map((f) => f.m.id)))}
      onOpen={record}
    />
  ) : (
    <ByDay rows={rows} selected={selected} selecting={selecting} toggle={toggle} onOpen={record} />
  );

  return (
    <>
      <header className="head">
        <h1>Movimientos</h1>
        {!wide && rows.length > 0 && (
          <button type="button" className="button quiet" onClick={() => (selecting ? finish() : setSelecting(true))}>
            {selecting ? "Cancelar" : "Seleccionar"}
          </button>
        )}
      </header>

      <div className="filters" role="search">
        <SearchBox value={filter.text ?? ""} onChange={(text) => applyFilter({ text })} />
        {wide ? (
          <Filters filter={filter} applyFilter={applyFilter} />
        ) : (
          <button type="button" className="button" onClick={() => setFiltering(true)}>
            Filtros{activeFilters ? ` (${activeFilters})` : ""}
          </button>
        )}
        {activeFilters + (filter.text ? 1 : 0) > 0 && (
          <button type="button" className="button quiet" onClick={() => navigate("/movimientos", { replace: true })}>
            Quitar filtros
          </button>
        )}
        {wide && exportLink}
      </div>

      {(selectedTxs.length > 0 || selecting) && <BatchBar selectedTxs={selectedTxs} onDone={finish} />}

      <Waiting listed={new Set(rows.map((f) => f.m.id))} />
      {!online && <p className="muted">Sin conexión solo están tus {RECENT} movimientos más recientes.</p>}

      {q.isPending ? (
        <Loading />
      ) : q.isError ? (
        <Failure error={q.error} onRetry={() => void q.refetch()} />
      ) : rows.length ? (
        <>
          {list}
          {q.hasNextPage && (
            <button type="button" className="button more" disabled={q.isFetchingNextPage} onClick={() => void q.fetchNextPage()}>
              {q.isFetchingNextPage ? "Cargando…" : "Ver más movimientos"}
            </button>
          )}
        </>
      ) : (
        <div className="empty">
          {search ? (
            <p>Ningún movimiento coincide con estos filtros.</p>
          ) : (
            <>
              <p>Aún no hay movimientos.</p>
              <button type="button" className="button strong" onClick={() => record()}>
                Registrar el primero
              </button>
            </>
          )}
        </div>
      )}

      <Sheet title="Filtros" open={filtering} onClose={() => setFiltering(false)}>
        <div className="form">
          <Filters filter={filter} applyFilter={applyFilter} />
          <button type="button" className="button strong" onClick={() => setFiltering(false)}>
            Ver movimientos
          </button>
          {exportLink}
        </div>
      </Sheet>
    </>
  );
}

function SearchBox({ value, onChange }: { value: string; onChange: (v: string) => void }) {
  const [text, setText] = useState(value);
  useEffect(() => setText(value), [value]);
  useEffect(() => {
    if (text === value) return;
    const t = setTimeout(() => onChange(text), 250);
    return () => clearTimeout(t);
    // Only when typing: `onChange` changes on every render.
  }, [text]);
  return (
    <input
      type="search"
      id="search"
      aria-label="Buscar en descripciones y notas"
      placeholder="Buscar"
      enterKeyHint="search"
      autoComplete="off"
      value={text}
      onChange={(e) => setText(e.target.value)}
    />
  );
}

type FiltersProps = { filter: ReturnType<typeof readFilter>; applyFilter: (c: FilterChange) => void };

function Filters({ filter, applyFilter }: FiltersProps) {
  const { data: accounts = [] } = useAccounts();
  const { data: categories = [] } = useCategories();
  const { data: suggestions } = useSuggestions();
  return (
    <>
      <Field label="Cuenta">
        {(a) => (
          <select {...a} value={filter.account_id ?? ""} onChange={(e) => applyFilter({ account_id: e.target.value })}>
            <option value="">Todas</option>
            {accounts.map((c) => (
              <option key={c.id} value={c.id}>
                {c.name}
              </option>
            ))}
          </select>
        )}
      </Field>
      <Field label="Categoría">
        {(a) => (
          <select {...a} value={filter.category_id ?? ""} onChange={(e) => applyFilter({ category_id: e.target.value, direct: "" })}>
            <option value="">Todas</option>
            <option value="none">Sin categoría</option>
            <CategoryOptions categories={categories} />
          </select>
        )}
      </Field>
      {filter.category_id && categories.some((c) => c.parent_id === filter.category_id) && (
        <label className="check">
          <input type="checkbox" checked={Boolean(filter.direct)} onChange={(e) => applyFilter({ direct: e.target.checked ? "true" : "" })} />
          Sin sus subcategorías
        </label>
      )}
      <Field label="Tipo">
        {(a) => (
          <select {...a} value={filter.kind ?? ""} onChange={(e) => applyFilter({ kind: e.target.value })}>
            <option value="">Todos</option>
            {Object.entries(KIND_NAME).map(([k, n]) => (
              <option key={k} value={k}>
                {n}
              </option>
            ))}
          </select>
        )}
      </Field>
      <Field label="Desde">
        {(a) => <input {...a} type="date" value={filter.from ?? ""} max={filter.to} onChange={(e) => applyFilter({ from: e.target.value })} />}
      </Field>
      <Field label="Hasta">
        {(a) => <input {...a} type="date" value={filter.to ?? ""} min={filter.from} onChange={(e) => applyFilter({ to: e.target.value })} />}
      </Field>
      {Boolean(suggestions?.tags.length) && (
        <Field label="Etiqueta">
          {(a) => (
            <select {...a} value={filter.tag ?? ""} onChange={(e) => applyFilter({ tag: e.target.value })}>
              <option value="">Todas</option>
              {suggestions!.tags.map((t) => (
                <option key={t}>{t}</option>
              ))}
            </select>
          )}
        </Field>
      )}
    </>
  );
}

function BatchBar({ selectedTxs, onDone }: { selectedTxs: Transaction[]; onDone: () => void }) {
  const { data: categories = [] } = useCategories();
  const [open, setOpen] = useState(false);
  const [category, setCategory] = useState("");
  const [tag, setTag] = useState("");
  const [date, setDate] = useState(today());
  const batch = useWrite((change: BatchChange) => applyBatch(selectedTxs, change));
  const undo = useWrite(restore);
  const n = useDeferredValue(selectedTxs.length);

  function apply(change: BatchChange) {
    const ids = selectedTxs.map((m) => m.id);
    batch.mutate(change, {
      onSuccess(r) {
        setOpen(false);
        onDone();
        const skipped = r.skipped ? `. ${r.skipped} sin cambio porque no corresponde` : "";
        if (change.action === "delete") {
          notify(`${countTransactions(r.applied, "eliminado")}${skipped}`, () =>
            undo.mutateAsync(ids).then((d) => notify(countTransactions(d.applied, "recuperado"))),
          );
        } else notify(`${countTransactions(r.applied, "actualizado")}${skipped}`);
      },
      onError: notifyError,
    });
  }

  return (
    <div className="batch" role="region" aria-label="Edición de varios movimientos">
      <p aria-live="polite">{n ? `${n} ${n === 1 ? "seleccionado" : "seleccionados"}` : "Toca los que quieras cambiar"}</p>
      <button type="button" className="button" disabled={!n || batch.isPending} onClick={() => setOpen(true)}>
        Cambiar
      </button>
      <button type="button" className="button danger" disabled={!n || batch.isPending} onClick={() => apply({ action: "delete" })}>
        Eliminar
      </button>
      <Sheet title={`Cambiar ${countTransactions(selectedTxs.length, "")}`} open={open} onClose={() => setOpen(false)}>
        <div className="form">
          <form className="action" onSubmit={(e) => (e.preventDefault(), apply({ action: "categorize", category_id: category || null }))}>
            <Field label="Categoría">
              {(a) => (
                <select {...a} value={category} onChange={(e) => setCategory(e.target.value)}>
                  <option value="">Sin categoría</option>
                  <CategoryOptions categories={categories.filter((c) => !c.system)} />
                </select>
              )}
            </Field>
            <button className="button">Cambiar categoría</button>
          </form>
          <form className="action" onSubmit={(e) => (e.preventDefault(), tag.trim() && apply({ action: "tag", tag }))}>
            <Field label="Etiqueta">{(a) => <input {...a} value={tag} maxLength={40} onChange={(e) => setTag(e.target.value)} />}</Field>
            <button className="button">Agregar etiqueta</button>
          </form>
          <form className="action" onSubmit={(e) => (e.preventDefault(), date && apply({ action: "change_date", date }))}>
            <Field label="Fecha">{(a) => <input {...a} type="date" value={date} onChange={(e) => setDate(e.target.value)} />}</Field>
            <button className="button">Cambiar fecha</button>
          </form>
        </div>
      </Sheet>
    </div>
  );
}

const countTransactions = (n: number, suffix: string) => `${n} ${n === 1 ? "movimiento" : "movimientos"}${suffix && ` ${suffix}${n === 1 ? "" : "s"}`}`;

type ListProps = { rows: Row[]; selected: ReadonlySet<string>; toggle: (id: string) => void; onOpen: (m: Transaction) => void };

function Table({ rows, selected, toggle, toggleAll, onOpen }: ListProps & { toggleAll: () => void }) {
  return (
    <table className="table">
      <thead>
        <tr>
          <th scope="col" className="mark">
            <input type="checkbox" aria-label="Seleccionar todos los que se ven" checked={selected.size > 0 && rows.every((f) => selected.has(f.m.id))} onChange={toggleAll} />
          </th>
          <th scope="col">Fecha</th>
          <th scope="col">Descripción</th>
          <th scope="col">Categoría</th>
          <th scope="col">Cuenta</th>
          <th scope="col" className="figure">
            Monto
          </th>
        </tr>
      </thead>
      <tbody>
        {rows.map(({ m, v }) => (
          <tr key={m.id} aria-selected={selected.has(m.id)}>
            <td className="mark">
              <input type="checkbox" aria-label={`Seleccionar ${v.title}`} checked={selected.has(m.id)} onChange={() => toggle(m.id)} />
            </td>
            <td className="date">{shortDate(m.date)}</td>
            <td className="description">
              <button type="button" onClick={() => onOpen(m)} title={v.title}>
                {v.title}
              </button>
              {m.assistant && <span className="tag">Banker</span>}
              {m.files.length > 0 && <span className="tag">{pluralize(m.files.length, "adjunto")}</span>}
              {m.tags.map((t) => (
                <span key={t} className="tag">
                  {t}
                </span>
              ))}
            </td>
            <td className="muted">{v.category}</td>
            <td className="muted">{v.account}</td>
            <td className={`figure ${v.signed && v.amount > 0 ? "inflow" : ""}`}>
              <Amount value={v.amount} currency={v.currency} signed={v.signed} />
            </td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}

function ByDay({ rows, selected, selecting, toggle, onOpen }: ListProps & { selecting: boolean }) {
  const days = Map.groupBy(rows, (f) => f.m.date);
  const base = useId();
  return [...days].map(([date, ofDay]) => (
    <section key={date} className="day" aria-labelledby={base + date}>
      <h2 id={base + date}>{dayName(date)}</h2>
      <ul>
        {ofDay.map(({ m, v }) => (
          <li key={m.id}>
            <button
              type="button"
              className="row"
              {...(selecting && { role: "checkbox", "aria-checked": selected.has(m.id) })}
              onClick={() => (selecting ? toggle(m.id) : onOpen(m))}
            >
              <span className="row-text">
                <span className="row-title">{v.title}</span>
                <span className="muted">{v.title === v.category ? v.account : `${v.category}, ${v.account}`}
                  {m.assistant && ", por el Banker"}
                  {m.files.length > 0 && `, ${pluralize(m.files.length, "adjunto")}`}
                </span>
              </span>
              <span className={v.signed && v.amount > 0 ? "inflow" : ""}>
                <Amount value={v.amount} currency={v.currency} signed={v.signed} />
              </span>
            </button>
          </li>
        ))}
      </ul>
    </section>
  ));
}
