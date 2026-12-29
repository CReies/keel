import { useState, type ComponentType, type FormEvent } from "react";
import type { Account } from "../../../../api/types/accounts/Account";
import type { AssetKind } from "../../../../api/types/investments/AssetKind";
import type { AssetQuote } from "../../../../api/types/investments/AssetQuote";
import type { AssetView } from "../../../../api/types/investments/AssetView";
import type { Currency } from "../../../../api/types/shared/Currency";
import type { Place } from "../../../../api/types/investments/Place";
import { Field } from "../../../../shared/ui/blocks/Field.tsx";
import { SheetFoot } from "../../../../shared/ui/blocks/SheetFoot.tsx";
import { placeDraft, placeOf } from "../../model/place.ts";
import { PlaceFields } from "../PlaceFields.tsx";
import { tr } from "../../../../shared/language/tr.ts";

export type AssetDraft = { name: string; kind: AssetKind; fund_code: string | null; quote: AssetQuote | null };

type Props = {
  asset?: AssetView | undefined;
  /** The investment account where it starts. */
  account?: string | undefined;
  kind?: AssetKind | undefined;
  accounts: Account[];
  /** Those a new platform can be in. */
  currencies?: Currency[];
  /** To choose a fund: it searches on its own. */
  FundPicker: ComponentType<{ value: string; onChange: (code: string) => void; onName: (name: string) => void }>;
  /** The same, for what a plugin knows the price of. */
  QuotePicker: ComponentType<{ value: AssetQuote | null; currency: Currency; error: string | undefined; onChange: (q: AssetQuote | null) => void }>;
  pending: boolean;
  error: unknown;
  onSubmit: (d: AssetDraft, place: Place) => void;
};

export function AssetForm({ asset, account, kind: proposed = "fund", accounts, currencies, FundPicker, QuotePicker, pending, error, onSubmit }: Props) {
  const [kind, setKind] = useState<AssetKind>(asset?.kind ?? proposed);
  const [name, setName] = useState(asset?.name ?? "");
  const [fund, setFund] = useState(asset?.fund_code ?? "");
  const [quote, setQuote] = useState(asset?.quote ?? null);
  const [place, setPlace] = useState(() => placeDraft(account));
  const [submitted, setSubmitted] = useState(false);
  const { place: target, error: placeError, currency } = placeOf(accounts, place);
  const nameError = name.trim() ? undefined : tr("Escribe un nombre para reconocerla.");

  // A price comes from a single place.
  const fundCode = (kind === "fund" && fund) || null;
  const source = fundCode ? null : quote && { ...quote, code: quote.code.trim() };
  const codeError = source && !source.code ? tr("Escribe el código.") : undefined;

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (nameError || codeError || (!asset && placeError)) return;
    onSubmit({ name: name.trim(), kind, fund_code: fundCode, quote: source }, target);
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <fieldset className="segment">
        <legend className="sr-only">{tr("Tipo de inversión")}</legend>
        {(["fund", "stock"] as const).map((k) => (
          <label key={k}>
            <input type="radio" name="asset-kind" checked={kind === k} onChange={() => setKind(k)} />
            <span>{k === "fund" ? tr("Fondo") : tr("Acción")}</span>
          </label>
        ))}
      </fieldset>
      {kind === "fund" && <FundPicker value={fund} onChange={setFund} onName={(n) => !name.trim() && setName(n)} />}
      {!fundCode && <QuotePicker value={quote} currency={asset?.currency ?? currency} error={submitted ? codeError : undefined} onChange={setQuote} />}
      <Field label={tr("Nombre")} error={submitted ? nameError : undefined}>
        {(a) => <input {...a} value={name} maxLength={80} autoComplete="off" onChange={(e) => setName(e.target.value)} />}
      </Field>
      {!asset && <PlaceFields accounts={accounts} draft={place} onChange={setPlace} error={submitted ? placeError : undefined} {...(currencies && { currencies })} />}
      <SheetFoot error={error} pending={pending} label={tr("Guardar")} />
    </form>
  );
}
