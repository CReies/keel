import type { CardInput } from "../../../api/types/CardInput";
import type { CardSettings } from "../../../api/types/CardSettings";
import type { Currency } from "../../../api/types/Currency";
import { notify } from "../../../shared/lib/toasts.ts";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { useSaveCard } from "../facades/cards.ts";
import { SettingsForm } from "../ui/SettingsForm.tsx";

type Props = { id: string; currency: Currency; settings: CardSettings | null; onClose: () => void };

export function SettingsSheet({ open, ...p }: Props & { open: boolean }) {
  return (
    <Sheet title="Configurar tarjeta" open={open} onClose={p.onClose}>
      <Editor {...p} />
    </Sheet>
  );
}

function Editor({ id, currency, settings, onClose }: Props) {
  const { mutate, isPending, error } = useSaveCard(id);
  const save = (d: Omit<CardInput, "version">) =>
    mutate(
      { ...d, version: settings?.version ?? 0 },
      {
        onSuccess() {
          onClose();
          notify("Tarjeta guardada");
        },
      },
    );
  return <SettingsForm currency={currency} settings={settings} pending={isPending} error={error} onSubmit={save} />;
}
