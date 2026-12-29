type Props = { official: boolean; others: boolean };

/** Who publishes what is shown: the license of the official data asks for it. */
export const Sources = ({ official, others }: Props) => (
  <p className="help">
    {official && (
      <>
        TRM y valores de fondos: Superintendencia Financiera de Colombia, en{" "}
        <a href="https://www.datos.gov.co" target="_blank" rel="noreferrer">
          datos.gov.co
        </a>
        ,{" "}
        <a href="https://creativecommons.org/licenses/by-sa/4.0/deed.es" target="_blank" rel="noreferrer">
          CC BY-SA 4.0
        </a>
        .{" "}
      </>
    )}
    {others && "Otras tasas: bancos centrales, a través de Frankfurter."}
  </p>
);
