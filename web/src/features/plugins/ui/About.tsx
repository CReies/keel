import { CROSS, EYE, Icon } from "../../../shared/ui/elements/Icon.tsx";
import { originOf } from "../model/plugins.ts";

/** What a plugin of a bank can and cannot do. It is not a promise of whoever made it: Keel does not let it. */
export function About({ version, author, official }: { version: string; author: string; official: boolean }) {
  return (
    <>
      <p className="muted">
        {originOf(version, official)} Hecho por {author}.
      </p>
      {!official && (
        <p>
          <strong>Nadie lo ha revisado.</strong> Instálalo solo si confías en quien lo hizo.
        </p>
      )}
      <ul className="plugin-reach">
        <li>
          <Icon d={EYE} size={18} />
          Verá completos los extractos que le des a leer.
        </li>
        <li>
          <Icon d={CROSS} size={18} />
          No puede enviarlos: no tiene internet.
        </li>
        <li>
          <Icon d={CROSS} size={18} />
          No guarda nada: revisas lo que leyó antes de que entre.
        </li>
      </ul>
    </>
  );
}
