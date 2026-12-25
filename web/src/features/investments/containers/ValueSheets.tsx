import type { AssetView } from "../../../api/types/AssetView";
import type { Currency } from "../../../api/types/Currency";
import { notify } from "../../../shared/lib/toasts.ts";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { useSavePrice } from "../facades/assets.ts";
import { useSaveRate } from "../facades/rates.ts";
import { inCurrency } from "../model/investments.ts";
import { ValueForm } from "../ui/ValueForm.tsx";

type SheetProps = { open: boolean; onClose: () => void };

const doneWith = (onClose: () => void) => ({
  onSuccess() {
    onClose();
    notify("Guardado");
  },
});

export const PriceSheet = ({ asset, open, onClose }: { asset: AssetView } & SheetProps) => (
  <Sheet title="Escribir precio" open={open} onClose={onClose}>
    <PriceEditor asset={asset} onClose={onClose} />
  </Sheet>
);

function PriceEditor({ asset, onClose }: { asset: AssetView; onClose: () => void }) {
  const { mutate, isPending, error } = useSavePrice(asset.id);
  return (
    <ValueForm
      label={`Valor de la unidad en ${inCurrency(asset.currency)}`}
      help="Vale desde esa fecha, hasta que haya uno más nuevo."
      pending={isPending}
      error={error}
      onSubmit={(date, price) => mutate({ date, price }, doneWith(onClose))}
    />
  );
}

export const RateSheet = ({ currency, open, onClose }: { currency: Exclude<Currency, "COP"> } & SheetProps) => (
  <Sheet title="Escribir tasa" open={open} onClose={onClose}>
    <RateEditor currency={currency} onClose={onClose} />
  </Sheet>
);

function RateEditor({ currency, onClose }: { currency: Exclude<Currency, "COP">; onClose: () => void }) {
  const { mutate, isPending, error } = useSaveRate();
  return (
    <ValueForm
      label={`Pesos por ${currency === "USD" ? "dólar" : "euro"}`}
      help={currency === "USD" ? "Reemplaza la TRM de ese día." : undefined}
      pending={isPending}
      error={error}
      onSubmit={(date, rate) => mutate({ currency, date, rate }, doneWith(onClose))}
    />
  );
}
