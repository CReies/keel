# Keel

Aplicación privada de finanzas personales. Un servidor en Rust con SQLite y una web para celular y computador. El [plan](docs/plan.md) explica las decisiones y las etapas.

## Instalar en la Raspberry

Necesitas Docker en la Raspberry (Raspberry Pi OS de 64 bits) y esta carpeta.

```sh
docker compose up -d --build
docker compose logs keel
```

Abre `http://RASPBERRY:8080` y crea tu contraseña con el código que aparece en los registros.

Si otro servicio ya usa el puerto 8080, crea un archivo `.env` junto a `compose.yaml` con el que prefieras, por ejemplo `KEEL_LOCAL_PORT=8095`.

No abras ese puerto en el router. Sin HTTPS, la contraseña viaja sin cifrar dentro de tu red. Cuando haya certificado, pon `KEEL_HTTPS: "1"` en `compose.yaml`.

Para construir en otro computador, usa `docker buildx build --platform linux/arm64 -t keel --output type=docker,dest=keel.tar .`, copia `keel.tar` y `compose.yaml`, y en la Raspberry ejecuta `docker load -i keel.tar` y `docker compose up -d`.

## Actualizar

Repite `docker compose up -d --build`. Si la base cambia de versión, Keel guarda antes una copia en `backups/`, dentro del volumen de datos.

## Importar

En Ajustes, «Importar movimientos» recibe:

- Extractos en PDF de Nequi, Nu Cuenta, tarjeta Nu, RappiCuenta, RappiCard y Davivienda, sueltos o en un ZIP. Se leen en el navegador. El archivo y su contraseña no salen del dispositivo; al servidor llega el texto.
- El ZIP que exporta Actual Budget. Si agregas también los extractos, cada cuenta entra hasta la fecha del último.
- CSV de cualquier banco. Puedes guardar las columnas como plantilla.

Verás qué entra antes de guardar. Repetir un archivo no duplica, y cada importación se puede deshacer completa. De las tarjetas, entran las compras, pagos e intereses de cada extracto, y su cupo y corte quedan configurados.

## Programar

En Programados agregas suscripciones, pagos, ingresos y transferencias que se repiten. Cada uno se registra solo en su fecha o espera tu confirmación. Si Keel estuvo apagado, al arrancar registra lo que faltó con la fecha que le tocaba, una sola vez.

El calendario y el panel muestran lo que debes pagar pronto, con los pagos de las tarjetas.

## Invertir

En Inversiones agregas CDT, fondos y acciones. Keel calcula cuánto valen hoy y cuánto han ganado, y avisa cuando un CDT está por vencer.

El dólar oficial (TRM) y el valor de los fondos se actualizan solos desde datos.gov.co; Keel necesita salida a internet para eso. Los demás precios se escriben a mano. Para que no consulte nada, descomenta `KEEL_PRICES: "off"` en `compose.yaml`.

## Objetivos, presupuestos y préstamos

En Objetivos dices para qué ahorras y qué parte de cada cuenta es para eso. El dinero no se mueve y Keel no deja asignar el mismo peso dos veces.

En Presupuestos pones cuánto quieres gastar al mes en una categoría y ves cuánto te queda.

En Préstamos anotas lo que debes y lo que te deben. Los abonos no son gastos: solo los intereses. Si el banco ya trajo el movimiento, elígelo en vez de escribirlo otra vez.

## Usar sin conexión

Con HTTPS, abre Keel una vez en Chrome y elige «Instalar aplicación» en el menú. Desde ahí abre aunque no haya red: ves los últimos datos y registras. Lo que registres se envía solo, una vez, cuando Keel esté abierto y vuelva la conexión.

Sin HTTPS no se puede instalar ni abrir sin red. Si la red se cae con Keel ya abierto, también puedes seguir registrando.

Cada dispositivo guarda una copia de lo último que viste. Usa bloqueo de pantalla y cierra sesión en los que no sean tuyos: eso la borra.

## Copiar y restaurar

Keel guarda una copia cada día y otra antes de importar o deshacer. Conserva las 7 más recientes, la última de cada una de 4 semanas y de cada uno de 12 meses. En Ajustes puedes hacer una en el momento y descargarlas.

Las copias quedan en `/data/backups`, en el mismo disco que la base. Para que sobrevivan a un daño del disco, monta una carpeta de otro y apunta `KEEL_BACKUPS` a ella. `compose.yaml` trae el ejemplo. La carpeta debe pertenecer al usuario 10001.

Para restaurar una copia, también en una instalación nueva:

```sh
docker compose up --no-start
docker compose stop
docker run --rm -v keel_data:/data -v "$PWD/keel-2027-03-01.db:/copy.db:ro" keel restore /copy.db
docker compose start
```

El archivo debe poder leerlo el usuario 10001 (`chmod 644`). Si ya había datos, Keel guarda antes una copia de ellos. `keel_data` es el volumen cuando la carpeta se llama `keel`; confírmalo con `docker volume ls`.

## Olvidé la contraseña

```sh
docker compose run --rm keel reset-password
docker compose restart
docker compose logs keel
```

Cierra todas las sesiones y muestra un código nuevo. Los datos no cambian.

## Desarrollar

Necesitas Rust (la versión está en `rust-toolchain.toml`), Node 24 y pnpm.

```sh
cargo run --bin keel      # API en el puerto 8080, datos en ./data
cd web && pnpm install && pnpm dev
```

Comprobar todo:

```sh
cargo test && cargo clippy --all-targets
cargo build --release
cd web && pnpm test && pnpm build && pnpm e2e
```

`cargo test` también genera los tipos de TypeScript de la API en `web/src/api/types`.

Las pruebas y maquetas usan solo datos inventados. Ningún dato real va al repositorio.
