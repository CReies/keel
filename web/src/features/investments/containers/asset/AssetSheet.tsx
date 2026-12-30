import { useState } from "react";
import type { AssetDetail } from "../../../../api/types/investments/AssetDetail";
import type { AssetKind } from "../../../../api/types/investments/AssetKind";
import type { AssetView } from "../../../../api/types/investments/AssetView";
import type { Place } from "../../../../api/types/investments/Place";
import { newId } from "../../../../shared/lib/id.ts";
import { mainCurrency } from "../../../../shared/lib/region.ts";
import { navigate } from "../../../../shared/lib/route.ts";
import { notify, notifyError } from "../../../../shared/lib/toasts.ts";
import { Sheet } from "../../../../shared/ui/layouts/Sheet.tsx";
import { useAccounts } from "../../../accounts/facades/accounts.ts";
import { useCurrencies } from "../../../region/facades/region.ts";
import { useChangeAsset, useCreateAsset } from "../../facades/assets.ts";
import { useRefreshPrices } from "../../facades/rates.ts";
import { assetPath } from "../../model/investments.ts";
import { AssetForm, type AssetDraft } from "../../ui/asset/AssetForm.tsx";
import { FundPicker } from "./FundPicker.tsx";
import { isLocal } from "../../../../shared/lib/edition.ts";
import { QuotePicker } from "./QuotePicker.tsx";
import { tr } from "../../../../shared/language/tr.ts";

type Props = { asset?: AssetView; account?: string | undefined; /** The one proposed for a new one. */ kind?: AssetKind; onClose: () => void };

/** Without a server nobody looks for prices: they are written by hand. */
const pickers = isLocal ? { FundPicker: () => null, QuotePicker: () => null } : { FundPicker, QuotePicker };

/** Adds a fund or a stock, or edits one. */
export function AssetSheet({ open, ...p }: Props & { open: boolean }) {
  return (
    <Sheet title={p.asset ? tr("Editar inversión") : tr("Agregar fondo o acción")} open={open} onClose={p.onClose}>
      {p.asset ? <Edit asset={p.asset} onClose={p.onClose} /> : <Add {...p} />}
    </Sheet>
  );
}

const sourceOf = (a: AssetView | undefined) => JSON.stringify(a && [a.fund_code, a.quote]);

/** The price of a source that was just chosen is asked for right away. */
function useFirstPrice() {
  const refresh = useRefreshPrices();
  return ({ asset }: AssetDetail, before?: AssetView) => {
    if ((asset.fund_code ?? asset.quote) && sourceOf(asset) !== sourceOf(before)) void refresh.mutateAsync(undefined).catch(notifyError);
  };
}

function Add({ account, kind, onClose }: Props) {
  const { data: accounts = [] } = useAccounts();
  const currencies = useCurrencies(mainCurrency());
  const [id] = useState(newId);
  const firstPrice = useFirstPrice();
  const { mutate, isPending, error } = useCreateAsset();
  const save = (d: AssetDraft, place: Place) =>
    mutate(
      { ...d, id, place },
      {
        onSuccess(saved) {
          onClose();
          notify(tr("Inversión guardada"));
          firstPrice(saved);
          navigate(assetPath(saved.asset.id));
        },
      },
    );
  return <AssetForm account={account} kind={kind} accounts={accounts} currencies={currencies} {...pickers} pending={isPending} error={error} onSubmit={save} />;
}

function Edit({ asset, onClose }: { asset: AssetView; onClose: () => void }) {
  const firstPrice = useFirstPrice();
  const { mutate, isPending, error } = useChangeAsset(asset.id);
  const save = (d: AssetDraft) =>
    mutate(
      { ...d, version: asset.version },
      {
        onSuccess(saved) {
          onClose();
          notify(tr("Inversión guardada"));
          firstPrice(saved, asset);
        },
      },
    );
  return <AssetForm asset={asset} accounts={[]} {...pickers} pending={isPending} error={error} onSubmit={save} />;
}
