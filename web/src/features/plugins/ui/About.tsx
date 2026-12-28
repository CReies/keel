import { CROSS, EYE, Icon } from "../../../shared/ui/elements/Icon.tsx";
import { listed, originOf } from "../model/plugins.ts";

type Props = {
  version: string;
  author: string;
  official: boolean;
  /** If it is given files to read. */
  statements: boolean;
  /** Those that Keel asks for it. */
  sites: string[];
};

/** What a plugin can and cannot do. It is not a promise of whoever made it: Keel does not let it. */
export function About({ version, author, official, statements, sites }: Props) {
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
        {statements && (
          <>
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
          </>
        )}
        {sites.length > 0 && (
          <li>
            <Icon d={EYE} size={18} />
            <span>
              Keel pedirá precios a <strong>{listed(sites)}</strong>. Le llega el código y la fecha, nunca cuánto tienes.
            </span>
          </li>
        )}
        {!statements && (
          <li>
            <Icon d={CROSS} size={18} />
            No se conecta por su cuenta: Keel pregunta por él.
          </li>
        )}
      </ul>
    </>
  );
}
