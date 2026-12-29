import { useState, type FormEvent } from "react";
import type { Currency } from "../../../api/types/shared/Currency";
import type { LoanDirection } from "../../../api/types/loans/LoanDirection";
import { today } from "../../../shared/lib/dates.ts";
import { newId } from "../../../shared/lib/id.ts";
import { parseAmount } from "../../../shared/lib/money/money.ts";
import { navigate } from "../../../shared/lib/route.ts";
import { notify } from "../../../shared/lib/toasts.ts";
import { AmountInput } from "../../../shared/ui/blocks/AmountInput.tsx";
import { CurrencyField } from "../../../shared/ui/blocks/CurrencyField.tsx";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { PastDate } from "../../../shared/ui/blocks/PastDate.tsx";
import { SheetFoot } from "../../../shared/ui/blocks/SheetFoot.tsx";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { useAccounts } from "../../accounts/facades/accounts.ts";
import { currenciesIn } from "../../accounts/model/accounts.ts";
import { isDuplicate, useCreateLoan } from "../facades/loans.ts";
import { useMoney } from "../facades/money.ts";
import { DIRECTION_NAME, loanPath, termErrors } from "../model/loans.ts";
import { TermFields } from "../ui/TermFields.tsx";
import { MoneyFields } from "./MoneyFields.tsx";
import { mainCurrency } from "../../../shared/lib/region.ts";
import { tr } from "../../../shared/language/tr.ts";

export function NewLoanSheet(p: { open: boolean; onClose: () => void }) {
  return (
    <Sheet title={tr("Agregar préstamo")} {...p}>
      <NewLoanForm onClose={p.onClose} />
    </Sheet>
  );
}

const NAMELESS: Record<LoanDirection, string> = { borrowed: tr("Escribe a quién le debes."), lent: tr("Escribe quién te debe.") };

function NewLoanForm({ onClose }: { onClose: () => void }) {
  const { data: accounts = [] } = useAccounts();
  const [id] = useState(newId);
  const [direction, setDirection] = useState<LoanDirection>("borrowed");
  const [name, setName] = useState("");
  const [currency, setCurrency] = useState<Currency>(mainCurrency);
  const [amount, setAmount] = useState("");
  const [date, setDate] = useState(today);
  const [terms, setTerms] = useState({ annual: "", due: "", installment: "" });
  const [submitted, setSubmitted] = useState(false);
  const money = useMoney(currency);
  const save = useCreateLoan();
  const borrowed = direction === "borrowed";
  const value = parseAmount(amount);
  const known = money.draft.place === "none";
  const errors = {
    name: name.trim() ? undefined : NAMELESS[direction],
    amount: money.existing || value ? undefined : tr("Escribe cuánto."),
    ...termErrors(terms),
    movement: money.incomplete ? tr("Elige el movimiento.") : undefined,
  };
  const shown = (e: string | undefined) => (submitted ? e : undefined);

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (Object.values(errors).some(Boolean)) return;
    save.mutate(
      { id, name: name.trim(), direction, currency, amount: value ?? 0, date, annual: terms.annual.trim() || null, due: terms.due || null, installment: parseAmount(terms.installment), money: money.money },
      {
        onSuccess() {
          onClose();
          notify(tr("Préstamo guardado"));
          navigate(loanPath(id));
        },
      },
    );
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <fieldset className="segment">
        <legend className="sr-only">{tr("Quién debe")}</legend>
        {(["borrowed", "lent"] as const).map((d) => (
          <label key={d}>
            <input
              type="radio"
              name="direction"
              checked={direction === d}
              onChange={() => {
                setDirection(d);
                money.setDraft({ ...money.draft, movement: undefined });
              }}
            />
            <span>{DIRECTION_NAME[d]}</span>
          </label>
        ))}
      </fieldset>
      <Field label={borrowed ? tr("A quién") : tr("Quién")} error={shown(errors.name)}>
        {(a) => <input {...a} value={name} maxLength={60} autoComplete="off" onChange={(e) => setName(e.target.value)} />}
      </Field>
      <CurrencyField value={currency} currencies={currenciesIn(accounts, currency)} onChange={setCurrency} />
      <MoneyFields
        money={money}
        label={borrowed ? tr("El dinero llegó a") : tr("El dinero salió de")}
        currency={currency}
        kind={borrowed ? "income" : "expense"}
        none={tr("Es de antes: anotar solo lo que falta")}
        error={shown(errors.movement)}
        duplicated={isDuplicate(save.error)}
      />
      {!money.existing && (
        <div className="pair">
          <Field label={known ? tr("Falta por pagar") : tr("Monto")} error={shown(errors.amount)}>
            {(a) => <AmountInput {...a} currency={currency} value={amount} onChange={setAmount} placeholder="0" />}
          </Field>
          <PastDate label={known ? tr("A la fecha") : tr("Fecha")} value={date} onChange={setDate} />
        </div>
      )}
      <TermFields currency={currency} terms={terms} onChange={setTerms} errors={submitted ? errors : {}} />
      <SheetFoot error={save.error} pending={save.isPending} label={tr("Guardar préstamo")} />
    </form>
  );
}
