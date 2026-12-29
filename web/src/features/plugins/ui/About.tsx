import { listed } from "../../../shared/language/listed.ts";
import { CROSS, EYE, Icon } from "../../../shared/ui/elements/Icon.tsx";
import { originOf } from "../model/plugins.ts";
import { tr } from "../../../shared/language/tr.ts";
import { rich } from "../../../shared/language/Rich.tsx";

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
        {tr("{originOf} Hecho por {author}.", { originOf: originOf(version, official), author })}
      </p>
      {!official && (
        <p>
          {rich("{strong} Instálalo solo si confías en quien lo hizo.", { strong: <strong>{tr("Nadie lo ha revisado.")}</strong> })}
        </p>
      )}
      <ul className="plugin-reach">
        {statements && (
          <>
            <li>
              <Icon d={EYE} size={18} />
              {tr("Verá completos los extractos que le des a leer.")}
            </li>
            <li>
              <Icon d={CROSS} size={18} />
              {tr("No puede enviarlos: no tiene internet.")}
            </li>
            <li>
              <Icon d={CROSS} size={18} />
              {tr("No guarda nada: revisas lo que leyó antes de que entre.")}
            </li>
          </>
        )}
        {sites.length > 0 && (
          <li>
            <Icon d={EYE} size={18} />
            <span>
              {rich("Keel pedirá precios a {strong}. Le llega el código y la fecha, nunca cuánto tienes.", { strong: <strong>{listed(sites)}</strong> })}
            </span>
          </li>
        )}
        {!statements && (
          <li>
            <Icon d={CROSS} size={18} />
            {tr("No se conecta por su cuenta: Keel pregunta por él.")}
          </li>
        )}
      </ul>
    </>
  );
}
