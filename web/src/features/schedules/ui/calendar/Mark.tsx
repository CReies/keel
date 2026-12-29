import type { EntryState } from "../../model/month.ts";
import { tr } from "../../../../shared/language/tr.ts";

const STATE_NAME: Record<EntryState, string> = { recorded: tr("Registrado"), due: tr("Por confirmar"), upcoming: tr("Programado") };

/** Filled for what already happened and hollow for what is scheduled: the colour is not the only difference. */
export const Mark = ({ state, said = false }: { state: EntryState; said?: boolean }) => (
  <>
    <span className={`kind-mark ${state}`} aria-hidden="true" />
    {said && <span className="sr-only">{STATE_NAME[state]}: </span>}
  </>
);

export const Legend = () => (
  <ul className="legend">
    {(["recorded", "upcoming", "due"] as const).map((state) => (
      <li key={state}>
        <Mark state={state} />
        {STATE_NAME[state]}
      </li>
    ))}
  </ul>
);
