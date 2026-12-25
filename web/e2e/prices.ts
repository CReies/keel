import { createServer } from "node:http";
import type { AddressInfo } from "node:net";
import { addDays, today } from "../src/shared/lib/dates.ts";

const fund = (kind: string, value: string) => ({
  tipo_entidad: "85", codigo_entidad: "14", codigo_negocio: "900001", principal_compartimento: "1", tipo_participacion: kind,
  nombre_entidad: "South Broker", nombre_patrimonio: "FONDO DE INVERSIÓN COLECTIVA ABIERTO SOUTHERN METALS", valor_unidad_operaciones: value,
});

/** Answers like the public source of prices, with made-up values: the tests never go out to the internet. */
export async function startPrices() {
  const day = addDays(today(), -2);
  const server = createServer((req, res) => {
    const url = new URL(req.url!, "http://localhost");
    const where = url.searchParams.get("$where") ?? "";
    const rows = url.pathname.startsWith("/32sa-8pi3")
      ? [{ valor: "4000.5", vigenciadesde: `${addDays(today(), -400)}T00:00:00.000` }]
      : url.searchParams.has("$group") ? [{ fecha_corte: `${day}T00:00:00.000`, n: "2" }]
      : where.startsWith("fecha_corte=") ? [fund("401", "7000"), fund("501", "6500.25")]
      : [{ fecha_corte: `${day}T00:00:00.000`, valor_unidad_operaciones: "7000" }, { fecha_corte: `${addDays(day, -30)}T00:00:00.000`, valor_unidad_operaciones: "5000" }];
    res.setHeader("content-type", "application/json").end(JSON.stringify(rows));
  });
  await new Promise<void>((ready) => server.listen(0, "127.0.0.1", ready));
  return { url: `http://127.0.0.1:${(server.address() as AddressInfo).port}`, close: () => server.close() };
}
