import { useState } from "react";
import type { Companion } from "../../../api/types/companion/Companion";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { useRemoveFriend } from "../facades/friends.ts";
import { aboutOf } from "../model/friends.ts";
import { tr } from "../../../shared/language/tr.ts";

/** What is known of one that the person brought, and how to take it away. */
export function OwnCompanion({ companion }: { companion: Companion }) {
  const [sure, setSure] = useState(false);
  const remove = useRemoveFriend();
  const { id, name } = companion;
  const confirm = () => remove.mutate(id, { onSuccess: () => notify(tr("{name} se quitó", { name })), onError: notifyError });
  return (
    <div className="own-companion">
      <p className="muted">{tr("{aboutOf} Solo la ves tú.", { aboutOf: aboutOf(companion) })}</p>
      <button type="button" className="button quiet" disabled={remove.isPending} onClick={sure ? confirm : () => setSure(true)}>
        {sure ? tr("Sí, quitar {name}", { name }) : tr("Quitar {name}", { name })}
      </button>
    </div>
  );
}
