# Keel

Finanzas personales en tu propio servidor. Keel es un servicio autoalojable: un binario en Rust con SQLite, una web para celular y computador que funciona sin conexión y una app para Android. Tus datos se quedan en tu instalación.

[Instalar](#instalar) · [Funciones](#funciones) · [Arquitectura](#arquitectura) · [Configuración](#configuración) · [Copias](#copias-y-restauración) · [Desarrollo](#desarrollo)

## Funciones

- **Movimientos.** Gastos, ingresos, transferencias, compras divididas en varias categorías y varias monedas.
- **Tarjetas de crédito.** Cupo disponible, cortes, cuotas, intereses y simulaciones.
- **Programados.** Suscripciones, pagos, ingresos y transferencias que se repiten, con calendario.
- **Adjuntos.** Fotos y documentos en cada movimiento, también sin conexión.
- **Inversiones.** CDT, fondos y acciones, con su valor y su ganancia. Se registran a mano o desde el extracto de la plataforma.
- **Planes.** Objetivos de ahorro con etapas, presupuestos mensuales y préstamos.
- **Cuotas.** Cuántas faltan y de cuánto es cada una, en compras con tarjeta y préstamos.
- **Panel.** Cuánto tienes, qué debes pagar pronto y cómo vas frente al periodo anterior.
- **Importación y cuadre.** Extractos en PDF, CSV, Actual Budget y categorías de Cashew.
- **Plugins.** Cada banco, plataforma de inversión o fuente de precios se instala aparte. Puedes hacer el tuyo y usarlo sin publicarlo.
- **Sin conexión.** Registras sin red y se envía solo, una vez.
- **Varios usuarios.** Cada persona con sus propias finanzas, en una base de datos aparte.
- **Apariencia.** Modo claro u oscuro y seis temas: Keel, Pastel, Puntos, Neón, Cristal y Estaciones, que cambia con la fecha, cada uno con sus formas, gráficos, cifras y vibraciones. Los adornos de temporada se pueden poner sobre cualquiera. Sobre cualquiera guardas los tuyos, con tu acento, tu fondo y el color de tus gráficos, iguales en todos tus dispositivos si quieres.
- **Asistente opcional.** El Banker arma movimientos a partir de texto, fotos o notas de voz, en Keel, en Discord o en Telegram, con un proveedor o con un modelo de tu red. La foto queda adjunta al movimiento que confirmes.
- **Tus datos.** Exportación a CSV y copias de seguridad automáticas.

La interfaz está en español, inglés, francés, alemán y ruso. Cada persona elige su idioma, su país y su moneda.

## Instalar

Necesitas un equipo de 64 bits (`amd64` o `arm64`) con Docker y Docker Compose.

```sh
git clone https://github.com/CReies/keel.git
cd keel
docker compose up -d --build
docker compose logs keel
```

Abre `http://localhost:8080` (o la dirección de tu servidor) y crea tu contraseña con el código que aparece en los registros. Quien lo hace primero es el administrador.

Para usar otro puerto, crea un archivo `.env` junto a `compose.yaml` con `KEEL_LOCAL_PORT=8095`.

### HTTPS

> [!IMPORTANT]
> Sin HTTPS la contraseña viaja sin cifrar. Antes de abrir Keel fuera de un entorno de confianza, ponlo detrás de un proxy inverso con TLS.

HTTPS también es necesario para instalar la web en el celular, abrirla sin red y usar el micrófono.

1. Configura tu proxy inverso para que reciba HTTPS y reenvíe al puerto de Keel.
2. Agrega `KEEL_HTTPS=1` al archivo `.env` y ejecuta `docker compose up -d`. Desde entonces solo se puede entrar por HTTPS. El navegador lo recuerda durante un año (HSTS): si vuelves a HTTP con la misma dirección, tendrás que borrar ese dato en el navegador.

Lo propio de tu instalación (redes, puertos, carpetas) va en `compose.override.yaml`, que Git ignora.

### Actualizar

```sh
git pull
docker compose up -d --build
```

Si la base cambia de formato, Keel guarda antes una copia en `backups/`, dentro del volumen de datos.

### Construir para otra arquitectura

```sh
docker buildx build --platform linux/arm64 -t keel --output type=docker,dest=keel.tar .
```

Copia `keel.tar` y `compose.yaml` al servidor y ejecuta `docker load -i keel.tar` y `docker compose up -d`.

## Arquitectura

```mermaid
flowchart LR
    subgraph Clientes
        Web["Web (PWA)<br/>React · TanStack Query · Dexie"]
        Android["App Android<br/>Compose · ViewModel · SQLite"]
    end

    subgraph Servidor["keel: un solo proceso"]
        API["API HTTP (Axum)<br/>sesiones y archivos de la web"]
        Tasks["Tareas<br/>programados · precios · copias<br/>asistente · Discord · Telegram"]
        Uses["keel-application<br/>casos de uso y puertos"]
        Core["keel-domain<br/>reglas financieras puras"]
    end

    subgraph Datos["/data"]
        System[("system.db<br/>usuarios y sesiones")]
        People[("keel.db<br/>una por persona")]
        Backups[("backups/")]
    end

    Web -->|JSON| API
    Android -->|JSON| API
    API --> Uses
    Tasks --> Uses
    Uses --> Core
    API --> System
    API --> People
    Tasks --> People
    Tasks --> Backups

    Tasks -.->|opcional| Prices["datos.gov.co<br/>Frankfurter"]
    API -.->|opcional| AI["Proveedor de IA"]
    Tasks -.->|opcional| Discord["Discord<br/>Telegram"]
```

| Parte | Carpeta | Tecnología | Responsabilidad |
|---|---|---|---|
| Reglas | `crates/domain` | Rust puro | Dinero, tarjetas, cuotas, intereses, programados. Sin base de datos, HTTP ni reloj: la fecha llega como parámetro |
| Casos de uso | `crates/application` | Rust | Lo que Keel hace, paso a paso, y lo que pide de fuera. No conoce HTTP ni SQLite |
| Servidor | `crates/infrastructure` | Axum, Tokio, SQLite (WAL) | API, sesiones, persistencia, tareas periódicas y entrega de la web |
| Web | `web` | React, Vite, TypeScript, TanStack Query | Interfaz y uso sin conexión. Los tipos de la API se generan desde Rust |
| Android | `android` | Kotlin, Jetpack Compose | App nativa sobre la misma API |
| Temas | `themes` | JSON | Los valores de cada tema. De ahí salen los estilos de la web y los de la app |

### Cómo seguir una operación

Al registrar un gasto, los dos clientes crean un identificador que conservan si el envío se interrumpe.

- **Web.** En `web/src/features/transactions`, el formulario conecta los campos de `ui` con los hooks de `facades`. Estos usan servicios para llamar a la API. Las reglas del formulario viven en `model`. En `web/src/infrastructure` están la cola de envío, el almacenamiento local y la sincronización. El arranque y las rutas están en `app` y los controles compartidos en `shared/ui`.
- **Android.** Cada funcionalidad reúne su interfaz, sus datos y sus reglas. La pantalla envía eventos al `ViewModel` y observa su estado. Cada sesión tiene su propio conjunto de modelos de pantalla y acceso a datos. Al cambiar de persona se descarta el anterior.
- **Servidor.** La sesión selecciona la base de la persona antes de llamar al caso de uso. La aplicación opera a través de puertos que implementa el adaptador de SQLite. El movimiento y sus partidas se guardan en una sola transacción. Una vista previa ejecuta la operación y revierte los cambios incluso si tuvo éxito.

### Principios

- **Una sola fuente de reglas.** Los clientes guardan la orden y el servidor aplica las reglas al recibirla.
- **Aislamiento por persona.** Cada quien tiene su base de datos. Una ruta recibe la base desde la sesión y no puede elegir otra.
- **Dinero exacto.** Centavos en enteros; tasas, cantidades y precios como decimal exacto. No se usa coma flotante.
- **Partidas.** Un movimiento agrupa partidas y cada una afecta una cuenta. Los saldos se calculan, nunca se guardan.
- **Reintentos seguros.** El identificador nace en el dispositivo, así que repetir un envío no duplica. Cada registro lleva versión y editar sobre una vieja se rechaza.

Las decisiones de diseño, con sus motivos, están en [docs/plan.md](docs/plan.md).

## Configuración

Las variables van en `compose.yaml`; `KEEL_LOCAL_PORT` y `KEEL_HTTPS` se pueden poner en `.env`.

| Variable | Por defecto | Para qué |
|---|---|---|
| `KEEL_LOCAL_PORT` | `8080` | Puerto publicado por Docker Compose |
| `KEEL_HTTPS` | `0` | `1` cuando Keel está detrás de HTTPS |
| `KEEL_PRICES` | datos.gov.co | `off` para escribir todos los precios y las tasas a mano |
| `KEEL_RATES` | Frankfurter | Tasas de las demás monedas. `off` para escribirlas a mano, o la dirección de [uno propio](https://frankfurter.dev) |
| `KEEL_PLUGINS` | la de Keel | Lista oficial de plugins. `off` para no consultarla, o la dirección de una propia |
| `KEEL_PLUGIN_SITES` | activado | `off` para que ningún plugin traiga precios. También queda en `off` con `KEEL_PRICES=off` |
| `KEEL_PROVIDERS` | vacío | Otras direcciones permitidas para el asistente, separadas por espacios. Las de tu red también se agregan en Ajustes → Banker |
| `KEEL_DISCORD` | activado | `off` para no usar Discord |
| `KEEL_TELEGRAM` | activado | `off` para no usar Telegram |
| `KEEL_BACKUPS` | `/data/backups` | Carpeta de las copias |
| `KEEL_PORT` | `8080` | Puerto en el que escucha el servidor |
| `KEEL_DATA` | `/data` en la imagen, `data` al desarrollar | Carpeta de los datos |

## Uso

### Usuarios

No hay registro abierto. El administrador invita en Ajustes → Sistema → Usuarios con un código de un solo uso que vence a los 7 días. La otra persona elige «Tengo un código» y crea su contraseña.

El administrador puede dar un código nuevo a quien olvidó la suya o desactivar a alguien, que pierde el acceso y conserva sus datos. Con un código nuevo, la contraseña anterior deja de servir y se cierran todas sus sesiones: si te pasa sin haberlo pedido, pregúntale al administrador.

Dentro de Keel, el administrador no ve las finanzas de los demás. Pero quien tenga un código puede entrar con él a esa cuenta, y quien administra el servidor puede leer sus archivos: usa el Keel de alguien en quien confíes.

Cada quien cambia su nombre y contraseña y cierra sus sesiones en «Mi cuenta».

### Importar

En Ajustes → Datos, «Importar movimientos» recibe:

- Extractos en PDF, sueltos o en un ZIP, de los bancos y las plataformas de inversión que tengan su [plugin](#plugins) instalado. Se leen en el dispositivo: el archivo y su contraseña no salen de él; al servidor llega el texto.
- CSV de cualquier origen. Puedes guardar las columnas como plantilla.
- El ZIP que exporta Actual Budget.
- El CSV de Cashew, solo para traer categorías y subcategorías.

De una plataforma entran el efectivo, las compras, las ventas y los dividendos. Keel compara el efectivo y las unidades con los del extracto y avisa si no coinciden.

Verás qué entra antes de guardar. Repetir un archivo no duplica y cada importación se puede deshacer completa.

### Plugins

Un plugin le enseña a Keel a leer los extractos de un banco o de una plataforma de inversión, o a traer el precio de lo que tienes. Sin plugins, los CSV, Actual y Cashew entran igual.

El administrador los instala en Ajustes → Plugins, desde la [lista oficial](https://github.com/CReies/keel-plugins) o desde un archivo `.keel`, y sirven para todas las personas de ese Keel. Los de la lista se comprueban con su huella antes de instalarse. Los de un archivo no los ha revisado nadie: instala solo los de alguien en quien confíes.

Cada plugin corre aislado dentro del servidor: recibe el texto del extracto y devuelve lo que leyó. No tiene internet ni ve archivos, cuentas o movimientos, y su memoria y su tiempo tienen un límite. Lo que lee se revisa en pantalla antes de entrar.

El que trae precios tampoco se conecta: dice qué dirección consultar, Keel la consulta y le pasa la respuesta. Antes de instalarlo se ven los sitios a los que pregunta, y no puede usar otros; si una versión nueva quiere uno más, Keel vuelve a pedir permiso. Solo sirven sitios de internet con HTTPS, nunca equipos de tu red. El sitio y el plugin reciben el código y las fechas, no cuánto tienes. Si el sitio pide una clave, el administrador la escribe en Plugins: se guarda cifrada y el plugin no la ve.

Si quitas uno, lo importado se queda. En [keel-plugins](https://github.com/CReies/keel-plugins) está cómo hacer el de tu banco, con una plantilla. Estos comandos lo revisan; el de precios usa una respuesta guardada y no se conecta:

```sh
keel plugin check mi-banco.keel extracto.txt
keel plugin check mi-fuente.keel price CODIGO respuesta.txt
```

Un `.keel` también puede ser una mascota para el Banker: un dibujo y una ficha, sin código. No la instala el administrador: cada persona agrega las suyas en Ajustes → Banker, hasta 12, y solo ella las ve. En [keel-plugins](https://github.com/CReies/keel-plugins#hacer-una-mascota) está cómo hacer una. La opción aparece cuando descubres las mascotas; eso se deja como sorpresa.

### Programados e inversiones

Cada programado se registra solo en su fecha o espera tu confirmación. Si Keel estuvo apagado, al arrancar registra lo que faltó con la fecha que le tocaba, una sola vez.

La tasa oficial del dólar en pesos colombianos (TRM) y el valor de los fondos se actualizan desde datos.gov.co; las tasas entre otras monedas, desde Frankfurter. Los demás precios se escriben a mano o los trae un plugin: al editar la inversión, elige quién trae su precio y con qué código. Lo que escribas siempre manda.

### Idioma

En Ajustes → Mi cuenta → Idioma. Vale para la web, la app, el Banker y los bots. La primera vez, Keel usa el del dispositivo si lo habla; si no, el inglés. En Android también se cambia desde los ajustes del teléfono. Lo que escribiste y tus categorías no cambian.

Keel se escribe en español. Las traducciones están en `languages` y ninguna la ha revisado todavía un hablante nativo: si ves algo raro, abre un issue.

### País y moneda

En Ajustes → Finanzas → País y moneda, cada persona elige su país, la moneda en la que se suman sus totales, su zona horaria, cómo se escriben los números y el impuesto por transacción. Cambiarlo no toca los movimientos ya registrados.

### Asistente

El Banker es opcional. Arma movimientos a partir de texto, fotos o voz, o de una foto explicada con voz, y nada se guarda sin tu confirmación.

1. Crea una clave con un proveedor: OpenAI, Anthropic u otro compatible con OpenAI. El uso lo cobra el proveedor. Si prefieres uno tuyo, mira [Con un modelo local](#con-un-modelo-local).
2. En Ajustes → Banker, elige proveedor y modelo, pega la clave y pon un tope mensual.

Lo que escribes, las fotos, los audios y las cifras que consulta se envían a ese proveedor. Keel borra los audios después de leerlos. Guarda las fotos en la conversación y en el movimiento que confirmes. Para usar un proveedor que no está en la lista, agrégalo a `KEEL_PROVIDERS`.

#### Con un modelo local

También puede usar un modelo que corra en tu red, con Ollama, llama.cpp, LM Studio, vLLM o cualquier programa compatible con la API de OpenAI. No necesita clave, no cuesta nada y lo que le escribes no sale de tu red.

1. Elige un modelo que sepa usar herramientas (en Ollama, los marcados con «tools») y, si quieres mandarle fotos, que las entienda.
2. Dale al menos 16.000 tokens de contexto. Con 4.096, el valor inicial de muchos programas, las instrucciones y tus cuentas dejan sin espacio a la conversación. Con Ollama, arráncalo con `OLLAMA_CONTEXT_LENGTH=16384` y, si está en otro equipo o fuera del contenedor de Keel, con `OLLAMA_HOST=0.0.0.0:11434`.
3. En Ajustes → Banker, el administrador elige «Modelo local» y agrega la dirección, por ejemplo `http://192.168.1.5:11434`. Dentro de un contenedor, `localhost` es el propio contenedor: usa la dirección del equipo o el nombre del servicio de Docker.
4. Cada persona elige esa dirección y escribe el nombre del modelo, como aparece en `ollama list`.

Solo se admiten direcciones privadas. No abras el puerto del modelo a internet: no pide contraseña. Los modelos pequeños se equivocan más: revisa cada movimiento antes de confirmarlo. Keel espera hasta 10 minutos por respuesta.

Para las notas de voz hace falta un servicio que reciba OGG, WebM o M4A en `/audio/transcriptions`. El de Ollama solo recibe WAV, así que no sirve para esto.

Para usarlo desde Discord:

1. El administrador crea una aplicación en el [portal de desarrolladores de Discord](https://discord.com/developers/applications), genera el token del bot (sin «Privileged Gateway Intents») y lo pega en Ajustes → Banker.
2. Cada persona agrega el bot a un servidor de Discord, pide su código con «Vincular mi cuenta» y se lo envía por mensaje privado.

Para usarlo desde Telegram:

1. El administrador crea un bot con [@BotFather](https://t.me/BotFather) (`/newbot`) y pega su token en Ajustes → Banker. Usa ese bot solo para Keel.
2. Cada persona toca «Vincular mi cuenta», abre el bot con el botón que aparece y toca «Iniciar».

Los bots responden solo por mensaje privado, y a cada quien solo sobre sus finanzas. Keel es quien se conecta a Discord y a Telegram: no hay que abrir puertos. Lo que hables con un bot, las fotos y los audios quedan también en ese servicio, aunque uses un modelo local. Los chats con bots de Telegram no van cifrados de extremo a extremo.

### Web sin conexión

Con HTTPS, instala la web desde el menú del navegador («Instalar» o «Agregar a la pantalla principal») y espera a que Ajustes → Sistema diga «Listo para abrir sin conexión». Lo que registres sin red se envía cuando Keel esté abierto y vuelva la conexión.

Cada dispositivo guarda una copia de lo último que viste, sin cifrado propio. Usa bloqueo de pantalla y cierra sesión en equipos ajenos.

### Exportar

En Ajustes → Datos, «Exportar movimientos» descarga un CSV para hojas de cálculo. En Movimientos puedes filtrar antes de exportar. Hay una fila por cada cuenta que toca un movimiento. El CSV no sirve para restaurar: para eso están las copias.

## App de Android

Necesita Android 15 o posterior y la misma versión que el servidor.

1. Instala el APK de tu versión, desde [Releases](https://github.com/CReies/keel/releases) cuando haya una publicada, o compílalo desde [`android/`](android).
2. Escribe la dirección de tu Keel, tu usuario y tu contraseña. Sin HTTPS, la app solo acepta direcciones de red local.
3. Crea un PIN. En Ajustes puedes sumar la huella o el rostro.

Incluye registro sin conexión con envío en segundo plano, acceso directo y widget para registrar, recordatorios de pagos y, si lo activas en Ajustes → Avisos y seguridad, propuestas de movimientos a partir de las notificaciones de pagos de las aplicaciones que elijas. Como el APK no viene de una tienda, Android pide antes «Permitir ajustes restringidos».

## Privacidad

Keel no incluye analítica ni publicidad. Solo sale de tu servidor:

| Qué | A dónde | Cómo evitarlo |
|---|---|---|
| Código público de un fondo y consultas de la TRM | datos.gov.co | `KEEL_PRICES=off` |
| Códigos de tus monedas y fechas, nunca montos | frankfurter.dev | `KEEL_RATES=off` |
| Códigos de lo que tienes y fechas, nunca cuánto | Los sitios que muestre cada plugin de precios | No instalarlo, o `KEEL_PLUGIN_SITES=off` |
| Mensajes, fotos, audios y cifras consultadas | El proveedor de IA que elijas | No configurar el asistente, o usar un modelo local |
| Conversaciones con los bots | Discord o Telegram | No configurar el bot, o `KEEL_DISCORD=off` y `KEEL_TELEGRAM=off` |

Si das acceso a otras personas, tú operas el servicio y respondes por sus datos ante las leyes que te apliquen.

## Copias y restauración

Keel guarda una copia diaria por persona y otra antes de importar o deshacer. Conserva las 7 más recientes, la última de cada una de 4 semanas y de cada uno de 12 meses.

Las copias quedan en `/data/backups`, en el mismo disco que la base. Para sobrevivir a un daño del disco, monta una carpeta de otro y apunta `KEEL_BACKUPS` a ella (`compose.yaml` trae el ejemplo). La carpeta debe pertenecer al usuario 10001. Las del administrador quedan en la raíz, las de los demás en `users/` y la de los usuarios en `system/`.

Las claves del proveedor y el token del bot se guardan cifrados. El secreto que los abre (`secret.key`) no va en las copias: en otra instalación hay que escribirlos de nuevo.

Para restaurar, deja la copia junto a `compose.yaml` y ejecuta:

```sh
chmod 644 keel-2027-03-01.db
docker compose stop
docker compose run --rm -v ./keel-2027-03-01.db:/copy.db:ro keel restore /copy.db
docker compose up -d
```

Así se restaura la cuenta del administrador. Para otra persona, agrega su nombre al final (`keel restore /copy.db Alex`); debe existir, así que invítala antes o restaura primero la copia de `system/`. Si ya había datos, Keel guarda antes una copia.

### Olvidé la contraseña

```sh
docker compose run --rm keel reset-password
```

Cierra las sesiones del administrador y muestra un código para crear otra contraseña. Con un nombre al final sirve para cualquier persona. Los datos no cambian.

## Desarrollo

Para aportar, empieza por [CONTRIBUTING.md](CONTRIBUTING.md). Antes de cambiar algo, lee [AGENTS.md](AGENTS.md): dónde va cada archivo y qué comprobar al terminar.

Necesitas Rust (la versión está en `rust-toolchain.toml`), Node 24 y pnpm.

```sh
cargo run --bin keel
```

Deja la API en el puerto 8080, con los datos en `./data`. En otra terminal:

```sh
cd web
pnpm install
pnpm dev
```

Comprobar todo:

```sh
cargo test && cargo clippy --all-targets
cargo build --release
cd web && pnpm test && pnpm build && pnpm e2e
```

Para compilar la app de Android de prueba («Keel prueba») necesitas además JDK 21 y el SDK de Android:

```sh
cd web && pnpm install && pnpm build:phone
cd ../android && ./gradlew :app:assemblePreview
```

El APK queda en `android/app/build/outputs/apk/preview/`.

- `cargo test` genera los tipos de TypeScript de la API en `web/src/api/types`.
- Los colores no se escriben en la web ni en la app: se cambian en `themes/` y se generan con `pnpm themes`, en `web`. Una prueba falla si algo quedó sin generar o si un tema no se lee bien.
- `pnpm --silent pdf-text extracto.pdf`, en `web`, escribe el texto de un PDF como lo recibe un plugin. Sirve para hacer uno; nada sale de tu equipo. La contraseña, si tiene, va en `PDF_PASSWORD`.
- `node e2e/volume.ts http://127.0.0.1:8080 CÓDIGO`, en `web`, llena un Keel vacío con datos inventados para medir. No lo uses en una instalación real.
- Cada cambio de la app se compila en GitHub Actions, con sus pruebas unitarias. De ahí sale «Keel prueba», que se instala aparte de la app real.
- Las pruebas en el emulador tardan más: corren al subir una etiqueta `v*` o al lanzarlas a mano. Cada clase de `android/e2e` es un grupo, con su propio emulador y su propio Keel, y todas corren a la vez. Lo que falla se repite una vez, solo y desde cero, y queda avisado.
  - Todas, antes de dar por terminado un cambio grande de la app: `gh workflow run android.yml --ref main`.
  - Solo lo que cambiaste: `-f only="CardsTest ThemesTest#c_pastel"`.
  - Con una app que ya se compiló, para no esperarla: `-f build=NÚMERO`, el de esa ejecución.
- Para publicar una versión, sube una etiqueta `vX.Y.Z` igual a la versión de `Cargo.toml`, numerada según las [reglas de versiones](AGENTS.md#versiones). El APK se firma con los secretos `KEEL_KEYSTORE_BASE64` (almacén con el alias `keel`) y `KEEL_KEYSTORE_PASSWORD`.

Las pruebas y maquetas usan solo datos inventados. Ningún dato real va al repositorio.

## Apoyar

Keel es gratis y no tiene versión de pago. Si te sirve, puedes apoyar su desarrollo en [GitHub Sponsors](https://github.com/sponsors/CReies). También ayuda contar qué falla o proponer mejoras.

## Licencia

Keel es software libre bajo la [GNU Affero General Public License 3.0 o posterior](LICENSE). Puedes usarlo, modificarlo y redistribuirlo. Si distribuyes una versión modificada, o la ofreces como servicio a través de una red, tienes que publicar su código con la misma licencia.

Lo de terceros conserva la suya. La lista completa, con sus avisos, está en [licencias.txt](web/public/licencias.txt) y en Ajustes → Sistema → Licencias:

- Las tipografías Keel Sans (a partir de Ancízar Sans) y Keel Dots (a partir de Doto) usan la [SIL Open Font License 1.1](web/src/font/README.md).
- La TRM y los valores de los fondos son datos de la Superintendencia Financiera de Colombia publicados en [datos.gov.co](https://www.datos.gov.co) con licencia [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/deed.es).
- Las tasas entre otras monedas son de los bancos centrales, a través de [Frankfurter](https://frankfurter.dev).
