import { tr } from "../../../shared/language/tr.ts";
import { Sheet } from "../../../shared/ui/layouts/Sheet.tsx";
import { useConnect } from "../facades/devices.ts";
import { reason } from "../model/words.ts";
import { Enter } from "./Enter.tsx";
import { FirstOne } from "./FirstOne.tsx";

/** What is left after Google: making a phrase, or writing the one of the other devices. */
export type Step = "new" | "locked";

export function Connect({ onStep }: { onStep: (step: Step) => void }) {
  const connect = useConnect();
  return (
    <>
      <button type="button" className="button connect" disabled={connect.isPending} onClick={() => connect.mutate(undefined, { onSuccess: (state) => state !== "open" && onStep(state) })}>
        {connect.isPending ? tr("Conectando…") : tr("Conectar Google Drive")}
      </button>
      {connect.isError && <p role="alert">{reason(connect.error)}</p>}
    </>
  );
}

/** `isFirstVisit`: there is nothing here yet that could be replaced. */
export function Steps({ step, isFirstVisit = false, onClose }: { step: Step | undefined; isFirstVisit?: boolean; onClose: () => void }) {
  return (
    <>
      <Sheet title={tr("Protege tus datos")} open={step === "new"} onClose={onClose}>
        <FirstOne onDone={onClose} />
      </Sheet>
      <Sheet title={tr("Abre tus datos")} open={step === "locked"} onClose={onClose}>
        <Enter isFirstVisit={isFirstVisit} onDone={onClose} />
      </Sheet>
    </>
  );
}
