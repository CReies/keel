import { readOpening } from "../../transactions/facades/changes.ts";
import { useRef, useState, type FormEvent } from "react";
import { messageOf } from "../../../shared/lib/errors.ts";
import { useSaveAccount } from "../facades/accounts.ts";
import type { Account } from "../../../api/types/accounts/Account";
import type { Currency } from "../../../api/types/shared/Currency";
import type { AccountKind } from "../../../api/types/accounts/AccountKind";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { parseAmount } from "../../../shared/lib/money/money.ts";
import { today } from "../../../shared/lib/dates.ts";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { newId } from "../../../shared/lib/id.ts";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { AmountInput } from "../../../shared/ui/blocks/AmountInput.tsx";
import { useRecord } from "../../transactions/containers/RecordSheet.tsx";
import { navigate } from "../../../shared/lib/route.ts";
import { ACCOUNT_KINDS, accountPath } from "../model/accounts.ts";
import { currencyTitle } from "../../../shared/lib/money/currencies.ts";
import { isTaxed, mainCurrency, taxName } from "../../../shared/lib/region.ts";
import { useCurrencies } from "../../region/facades/region.ts";
import { tr } from "../../../shared/language/tr.ts";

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
    <Sheet title={account ? tr("Editar cuenta") : tr("Agregar cuenta")} open={open} onClose={onClose}>
      <EditForm key={key} draftId={key} account={account} onDone={onClose} />
    </Sheet>
  );
}

function EditForm({ account, draftId, onDone }: { account: Account | undefined; draftId: string; onDone: () => void }) {
  const [name, setName] = useState(account?.name ?? "");
  const [kind, setKind] = useState<AccountKind>(account?.kind ?? "bank");
  const [currency, setCurrency] = useState<Currency>(account?.currency ?? mainCurrency());
  const [chargesGmf, setChargesGmf] = useState(account?.charges_gmf ?? false);
  const [balance, setBalance] = useState("");
  const [date, setDate] = useState(today());
  const [submitted, setSubmitted] = useState(false);
  const currencies = useCurrencies(currency);
  const nameRef = useRef<HTMLInputElement>(null);
  const record = useRecord();

  const save = useSaveAccount(account, {
    id: draftId,
    name,
    kind,
    currency,
    charges_gmf: chargesGmf,
    opening_balance: parseAmount(balance) ?? 0,
    opening_date: date,
  });
  const nameError = name.trim() ? undefined : tr("Escribe el nombre de la cuenta.");
  const balanceError = balance && parseAmount(balance) === null ? tr("Ese monto no se puede leer.") : undefined;

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (nameError) return nameRef.current?.focus();
    if (balanceError) return;
    save.mutate(account?.archived ?? false, {
      onSuccess() {
        onDone();
        notify(tr("Cuenta guardada"));
        // What it holds is added from its page.
        if (!account && kind === "investment") navigate(accountPath({ id: draftId, kind }));
      },
    });
  }

  async function fixOpeningBalance() {
    try {
      const opening = await readOpening(account!.id);
      onDone();
      record(opening);
    } catch (e) {
      notifyError(e);
    }
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <Field label={tr("Nombre")} error={submitted ? nameError : undefined}>
        {(a) => <input {...a} ref={nameRef} value={name} maxLength={60} autoComplete="off" onChange={(e) => setName(e.target.value)} />}
      </Field>
      <div className="pair">
        <Field label={tr("Tipo")} help={!account && kind === "investment" ? tr("Un comisionista o una plataforma. Al guardarla agregas lo que tienes ahí.") : undefined}>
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
        <Field label={tr("Moneda")}>
          {(a) => (
            <select {...a} value={currency} disabled={Boolean(account)} onChange={(e) => setCurrency(e.target.value as Currency)}>
              {currencies.map((c) => (
                <option key={c} value={c}>
                  {currencyTitle(c)}
                </option>
              ))}
            </select>
          )}
        </Field>
      </div>
      {!account && (
        <div className="pair">
          <Field label={tr("Saldo inicial")} help={tr("Con signo menos si debes.")} error={submitted ? balanceError : undefined}>
            {(a) => <AmountInput {...a} currency={currency} value={balance} onChange={setBalance} signed placeholder="0" />}
          </Field>
          <Field label={tr("Saldo a la fecha")}>
            {(a) => <input {...a} type="date" value={date} onChange={(e) => e.target.value && setDate(e.target.value)} />}
          </Field>
        </div>
      )}
      {isTaxed(currency) && (
        <label className="check">
          <input type="checkbox" checked={chargesGmf} onChange={(e) => setChargesGmf(e.target.checked)} />
          {tr("Cobra {taxName}", { taxName: taxName() })}
        </label>
      )}
      <footer className="sheet-foot">
        {save.isError && (
          <p className="error" role="alert">
            {messageOf(save.error)}
          </p>
        )}
        <button className="button strong" disabled={save.isPending}>
          {save.isPending ? tr("Guardando…") : tr("Guardar cuenta")}
        </button>
        {account && !account.archived && (
          <button type="button" className="button" onClick={() => void fixOpeningBalance()}>
            {tr("Corregir saldo inicial")}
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
                  notify(account.archived ? tr("Cuenta reactivada") : tr("Cuenta archivada"));
                },
              })
            }
          >
            {account.archived ? tr("Reactivar cuenta") : tr("Archivar cuenta")}
          </button>
        )}
      </footer>
    </form>
  );
}
