import { messageOf } from "../../../shared/lib/errors.ts";
import { useRegion } from "../../../shared/lib/region.ts";
import { Link } from "../../../shared/ui/elements/Link.tsx";
import { useRegionOptions, useSaveRegion } from "../facades/region.ts";
import { proposalText, zoneName } from "../model/region.ts";
import { tr } from "../../../shared/language/tr.ts";

/** For who starts: what fits their device, to take it as it is or to change it. */
export function RegionProposal() {
  const { chosen, region } = useRegion();
  const { data } = useRegionOptions(!chosen);
  const save = useSaveRegion();
  if (chosen || !data) return null;
  const { proposal } = data;
  // Where Keel already is, there is nothing to accept.
  const same = JSON.stringify(proposal) === JSON.stringify(region);
  return (
    <section className="proposed-region" aria-labelledby="t-region">
      <h2 id="t-region">{tr("¿Dónde llevas tus cuentas?")}</h2>
      <p>
        {tr("{proposalText}, con la hora de {zoneName}.", { proposalText: proposalText(proposal), zoneName: zoneName(proposal.zone) })}
      </p>
      <div className="actions">
        {!same && (
          <button type="button" className="button strong" disabled={save.isPending} onClick={() => save.mutate(proposal)}>
            {tr("Sí, ahí")}
          </button>
        )}
        <Link className="button" href="/pais">
          {tr("Cambiar")}
        </Link>
      </div>
      {save.isError && (
        <p className="error" role="alert">
          {messageOf(save.error)}
        </p>
      )}
    </section>
  );
}
