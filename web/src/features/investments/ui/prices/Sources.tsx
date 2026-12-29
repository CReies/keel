import { tr } from "../../../../shared/language/tr.ts";
import { rich } from "../../../../shared/language/Rich.tsx";

type Props = { official: boolean; others: boolean };

/** Who publishes what is shown: the license of the official data asks for it. */
export const Sources = ({ official, others }: Props) => (
  <p className="help">
    {official && (
      <>
        {rich("TRM y valores de fondos: Superintendencia Financiera de Colombia, en {link}, {link2}.", { link: <a href="https://www.datos.gov.co" target="_blank" rel="noreferrer">
          {tr("datos.gov.co")}
        </a>, link2: <a href="https://creativecommons.org/licenses/by-sa/4.0/deed.es" target="_blank" rel="noreferrer">
          {tr("CC BY-SA 4.0")}
        </a> })}{" "}
      </>
    )}
    {others && tr("Otras tasas: bancos centrales, a través de Frankfurter.")}
  </p>
);
