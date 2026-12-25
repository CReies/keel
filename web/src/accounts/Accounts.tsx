import { useRef, useState, type FormEvent } from "react";
import { messageOf } from "../shared/lib/errors.ts";
import { request } from "../infrastructure/http/client.ts";
import { useAccounts } from "../features/accounts/facades/accounts.ts";
import { useWrite } from "../infrastructure/query/write.ts";
import type { Account } from "../api/types/Account";
import type { Currency } from "../api/types/Currency";
import type { TransactionPage } from "../api/types/TransactionPage";
import type { AccountKind } from "../api/types/AccountKind";
import { notify, notifyError } from "../shared/lib/toasts.ts";
import { CURRENCY_NAME, parseAmount } from "../shared/lib/money.ts";
import { shortDate, today } from "../shared/lib/dates.ts";
import { Sheet } from "../shared/ui/layouts/Sheet.tsx";
import { newId } from "../shared/lib/id.ts";
import { Field } from "../shared/ui/blocks/Field.tsx";
import { AmountInput } from "../shared/ui/blocks/AmountInput.tsx";
import { Loading, Failure } from "../shared/ui/blocks/states.tsx";
import { Amount } from "../shared/ui/elements/Amount.tsx";
import { Link } from "../shared/ui/elements/Link.tsx";
import { useRecord } from "../transactions/RecordSheet.tsx";
import { ACCOUNT_KINDS, accountPath, groupAccounts, type AccountGroup, type AccountSection } from "../features/accounts/model/accounts.ts";

export function Accounts() {
  const q = useAccounts();
  const [creating, setCreating] = useState(false);
  if (q.isPending) return <Loading />;
  if (q.isError) return <Failure error={q.error} onRetry={() => void q.refetch()} />;
  const active = q.data.filter((c) => !c.archived);
  const archived = q.data.filter((c) => c.archived);
  return (
    <>
      <header className="head">
        <h1>Cuentas</h1>
        <button type="button" className={active.length ? "button" : "button strong"} onClick={() => setCreating(true)}>
          Agregar cuenta
        </button>
      </header>
      {active.length ? (
        groupAccounts(active).map((g) => <List key={g.title} group={g} />)
      ) : (
        <div className="empty">
          <p>Agrega tus bancos, billeteras y efectivo con el saldo que tienen hoy, o importa tus extractos.</p>
          <Link className="button" href="/importar">
            Importar
          </Link>
        </div>
      )}
      {active.length > 0 && (
        <div className="actions">
          {!active.some((c) => c.kind === "investment") && (
            <Link className="button wrap" href="/inversiones">
              Agregar un CDT, un fondo o acciones
            </Link>
          )}
          {!active.some((c) => c.kind === "loan") && (
            <Link className="button wrap" href="/prestamos">
              Agregar un préstamo
            </Link>
          )}
        </div>
      )}
      {archived.length > 0 && (
        <details className="archived">
          <summary>Archivadas ({archived.length})</summary>
          <AccountLines accounts={archived} />
        </details>
      )}
      <AccountSheet open={creating} onClose={() => setCreating(false)} />
    </>
  );
}

const MORE: Partial<Record<AccountSection, [path: string, text: string]>> = {
  cards: ["/tarjetas", "Ver cupos"],
  investments: ["/inversiones", "Ver inversiones"],
  lent: ["/prestamos", "Ver préstamos"],
  borrowed: ["/prestamos", "Ver préstamos"],
};

function List({ group }: { group: AccountGroup }) {
  const more = MORE[group.section];
  return (
    <section className="sum">
      {more ? (
        <header className="head">
          <h2>{group.title}</h2>
          <Link className="button quiet" href={more[0]}>
            {more[1]}
          </Link>
        </header>
      ) : (
        <h2>{group.title}</h2>
      )}
      <AccountLines accounts={group.accounts} />
      {group.accounts.length > 1 && (
        <p className="line total">
          <span>Total</span>
          <Amount value={group.total} currency={group.currency} />
        </p>
      )}
    </section>
  );
}

const AccountLines = ({ accounts }: { accounts: Account[] }) => (
  <ul>
    {accounts.map((c) => (
      <li key={c.id}>
        <Link className="line" href={accountPath(c)}>
          <span>
            {c.name}
            <AccountStatus account={c} />
          </span>
          <Amount value={c.value} currency={c.currency} />
        </Link>
      </li>
    ))}
  </ul>
);

export function AccountStatus({ account: c }: { account: Account }) {
  if (c.kind === "investment" || c.kind === "loan") return null;
  if (!c.closed_until) return <span className="status muted">Sin cuadrar</span>;
  if (!c.closed_change) return <span className="status muted">Cuadrada al {shortDate(c.closed_until)}</span>;
  return <span className="status error">Cambió después de cuadrarla al {shortDate(c.closed_until)}</span>;
}

/** Creates an account or edits the one it receives. */
export function AccountSheet({ account, open, onClose }: { account?: Account; open: boolean; onClose: () => void }) {
  const [key, setKey] = useState(newId);
  const [wasOpen, setWasOpen] = useState(open);
  // Every opening starts with a clean form.
  if (wasOpen !== open) {
    setWasOpen(open);
    if (open) setKey(newId());
  }
  return (
    <Sheet title={account ? "Editar cuenta" : "Agregar cuenta"} open={open} onClose={onClose}>
      <EditForm key={key} draftId={key} account={account} onDone={onClose} />
    </Sheet>
  );
}

function EditForm({ account, draftId, onDone }: { account: Account | undefined; draftId: string; onDone: () => void }) {
  const [name, setName] = useState(account?.name ?? "");
  const [kind, setKind] = useState<AccountKind>(account?.kind ?? "bank");
  const [currency, setCurrency] = useState<Currency>(account?.currency ?? "COP");
  const [chargesGmf, setChargesGmf] = useState(account?.charges_gmf ?? false);
  const [balance, setBalance] = useState("");
  const [date, setDate] = useState(today());
  const [submitted, setSubmitted] = useState(false);
  const nameRef = useRef<HTMLInputElement>(null);
  const record = useRecord();

  const save = useWrite((archived: boolean) =>
    account
      ? request<Account>("PUT", `/accounts/${account.id}`, { version: account.version, name, kind, charges_gmf: chargesGmf, archived })
      : request<Account>("POST", "/accounts", {
          id: draftId,
          name,
          kind,
          currency,
          charges_gmf: chargesGmf,
          opening_balance: parseAmount(balance) ?? 0,
          opening_date: date,
        }),
  );
  const nameError = name.trim() ? undefined : "Escribe el nombre de la cuenta.";
  const balanceError = balance && parseAmount(balance) === null ? "Ese monto no se puede leer." : undefined;

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (nameError) return nameRef.current?.focus();
    if (balanceError) return;
    save.mutate(account?.archived ?? false, {
      onSuccess() {
        onDone();
        notify("Cuenta guardada");
      },
    });
  }

  async function fixOpeningBalance() {
    try {
      const p = await request<TransactionPage>("GET", `/transactions?kind=opening&account_id=${account!.id}`);
      onDone();
      record(p.transactions[0]);
    } catch (e) {
      notifyError(e);
    }
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <Field label="Nombre" error={submitted ? nameError : undefined}>
        {(a) => <input {...a} ref={nameRef} value={name} maxLength={60} autoComplete="off" onChange={(e) => setName(e.target.value)} />}
      </Field>
      <div className="pair">
        <Field label="Tipo">
          {(a) => (
            <select {...a} value={kind} onChange={(e) => setKind(e.target.value as AccountKind)}>
              {ACCOUNT_KINDS.map(([k, n]) => (
                <option key={k} value={k}>
                  {n}
                </option>
              ))}
            </select>
          )}
        </Field>
        <Field label="Moneda">
          {(a) => (
            <select {...a} value={currency} disabled={Boolean(account)} onChange={(e) => setCurrency(e.target.value as Currency)}>
              {Object.entries(CURRENCY_NAME).map(([k, n]) => (
                <option key={k} value={k}>
                  {n}
                </option>
              ))}
            </select>
          )}
        </Field>
      </div>
      {!account && (
        <div className="pair">
          <Field label="Saldo inicial" help="Con signo menos si debes." error={submitted ? balanceError : undefined}>
            {(a) => <AmountInput {...a} value={balance} onChange={setBalance} signed placeholder="0" />}
          </Field>
          <Field label="Saldo a la fecha">
            {(a) => <input {...a} type="date" value={date} onChange={(e) => e.target.value && setDate(e.target.value)} />}
          </Field>
        </div>
      )}
      {currency === "COP" && (
        <label className="check">
          <input type="checkbox" checked={chargesGmf} onChange={(e) => setChargesGmf(e.target.checked)} />
          Cobra 4x1000
        </label>
      )}
      <footer className="sheet-foot">
        {save.isError && (
          <p className="error" role="alert">
            {messageOf(save.error)}
          </p>
        )}
        <button className="button strong" disabled={save.isPending}>
          {save.isPending ? "Guardando…" : "Guardar cuenta"}
        </button>
        {account && !account.archived && (
          <button type="button" className="button" onClick={() => void fixOpeningBalance()}>
            Corregir saldo inicial
          </button>
        )}
        {account && (
          <button
            type="button"
            className="button quiet"
            disabled={save.isPending}
            onClick={() =>
              save.mutate(!account.archived, {
                onSuccess() {
                  onDone();
                  notify(account.archived ? "Cuenta reactivada" : "Cuenta archivada");
                },
              })
            }
          >
            {account.archived ? "Reactivar cuenta" : "Archivar cuenta"}
          </button>
        )}
      </footer>
    </form>
  );
}
