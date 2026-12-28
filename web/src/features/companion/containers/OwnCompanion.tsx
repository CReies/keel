import { useState } from "react";
import type { Companion } from "../../../api/types/Companion";
import { notify, notifyError } from "../../../shared/lib/toasts.ts";
import { useRemoveFriend } from "../facades/friends.ts";
import { aboutOf } from "../model/friends.ts";

/** What is known of one that the person brought, and how to take it away. */
export function OwnCompanion({ companion }: { companion: Companion }) {
  const [sure, setSure] = useState(false);
  const remove = useRemoveFriend();
  const { id, name } = companion;
  const confirm = () => remove.mutate(id, { onSuccess: () => notify(`${name} se quitó`), onError: notifyError });
  return (
    <div className="own-companion">
      <p className="muted">{aboutOf(companion)} Solo la ves tú.</p>
      <button type="button" className="button quiet" disabled={remove.isPending} onClick={sure ? confirm : () => setSure(true)}>
        {sure ? `Sí, quitar ${name}` : `Quitar ${name}`}
      </button>
    </div>
  );
}
