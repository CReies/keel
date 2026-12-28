import { useState, type ComponentType, type FormEvent } from "react";
import type { Account } from "../../../api/types/Account";
import type { AssetKind } from "../../../api/types/AssetKind";
import type { AssetView } from "../../../api/types/AssetView";
import type { Currency } from "../../../api/types/Currency";
import type { Place } from "../../../api/types/Place";
import { Field } from "../../../shared/ui/blocks/Field.tsx";
import { SheetFoot } from "../../../shared/ui/blocks/SheetFoot.tsx";
import { placeDraft, placeOf } from "../model/place.ts";
import { PlaceFields } from "./PlaceFields.tsx";

export type AssetDraft = { name: string; kind: AssetKind; fund_code: string | null };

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
  pending: boolean;
  error: unknown;
  onSubmit: (d: AssetDraft, place: Place) => void;
};

export function AssetForm({ asset, account, kind: proposed = "fund", accounts, currencies, FundPicker, pending, error, onSubmit }: Props) {
  const [kind, setKind] = useState<AssetKind>(asset?.kind ?? proposed);
  const [name, setName] = useState(asset?.name ?? "");
  const [fund, setFund] = useState(asset?.fund_code ?? "");
  const [place, setPlace] = useState(() => placeDraft(account));
  const [submitted, setSubmitted] = useState(false);
  const { place: target, error: placeError } = placeOf(accounts, place);
  const nameError = name.trim() ? undefined : "Escribe un nombre para reconocerla.";

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (nameError || (!asset && placeError)) return;
    onSubmit({ name: name.trim(), kind, fund_code: (kind === "fund" && fund) || null }, target);
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      <fieldset className="segment">
        <legend className="sr-only">Tipo de inversión</legend>
        {(["fund", "stock"] as const).map((k) => (
          <label key={k}>
            <input type="radio" name="asset-kind" checked={kind === k} onChange={() => setKind(k)} />
            <span>{k === "fund" ? "Fondo" : "Acción"}</span>
          </label>
        ))}
      </fieldset>
      {kind === "fund" && <FundPicker value={fund} onChange={setFund} onName={(n) => !name.trim() && setName(n)} />}
      <Field label="Nombre" error={submitted ? nameError : undefined}>
        {(a) => <input {...a} value={name} maxLength={80} autoComplete="off" onChange={(e) => setName(e.target.value)} />}
      </Field>
      {!asset && <PlaceFields accounts={accounts} draft={place} onChange={setPlace} error={submitted ? placeError : undefined} {...(currencies && { currencies })} />}
      <SheetFoot error={error} pending={pending} label="Guardar" />
    </form>
  );
}
