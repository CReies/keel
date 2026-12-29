import type { AssetView } from "../../../../api/types/investments/AssetView";
import type { Currency } from "../../../../api/types/shared/Currency";
import { notify } from "../../../../shared/lib/toasts.ts";
import { Sheet } from "../../../../shared/ui/layouts/Sheet.tsx";
import { useSavePrice } from "../../facades/assets.ts";
import { useSaveRate } from "../../facades/rates.ts";
import { inCurrency } from "../../model/investments.ts";
import { ValueForm } from "../../ui/prices/ValueForm.tsx";
import { currencyTitle, oneName } from "../../../../shared/lib/money/currencies.ts";
import { mainCurrency } from "../../../../shared/lib/region.ts";
import { tr } from "../../../../shared/language/tr.ts";

type SheetProps = { open: boolean; onClose: () => void };

const doneWith = (onClose: () => void) => ({
  onSuccess() {
    onClose();
    notify(tr("Guardado"));
  },
});

export const PriceSheet = ({ asset, open, onClose }: { asset: AssetView } & SheetProps) => (
  <Sheet title={tr("Escribir precio")} open={open} onClose={onClose}>
    <PriceEditor asset={asset} onClose={onClose} />
  </Sheet>
);

function PriceEditor({ asset, onClose }: { asset: AssetView; onClose: () => void }) {
  const { mutate, isPending, error } = useSavePrice(asset.id);
  return (
    <ValueForm
      label={tr("Valor de la unidad en {inCurrency}", { inCurrency: inCurrency(asset.currency) })}
      help={tr("Vale desde esa fecha, hasta que haya uno más nuevo.")}
      pending={isPending}
      error={error}
      onSubmit={(date, price) => mutate({ date, price }, doneWith(onClose))}
    />
  );
}

export const RateSheet = ({ currency, open, onClose }: { currency: Currency } & SheetProps) => (
  <Sheet title={tr("Escribir tasa")} open={open} onClose={onClose}>
    <RateEditor currency={currency} onClose={onClose} />
  </Sheet>
);

function RateEditor({ currency, onClose }: { currency: Currency; onClose: () => void }) {
  const { mutate, isPending, error } = useSaveRate();
  return (
    <ValueForm
      label={tr("{currencyTitle} por {oneName}", { currencyTitle: currencyTitle(mainCurrency()), oneName: oneName(currency) })}
      help={currency === "USD" && mainCurrency() === "COP" ? tr("Reemplaza la TRM de ese día.") : tr("Reemplaza la publicada de ese día.")}
      pending={isPending}
      error={error}
      onSubmit={(date, rate) => mutate({ currency, date, rate }, doneWith(onClose))}
    />
  );
}
