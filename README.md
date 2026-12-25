# Keel

Aplicación privada de finanzas personales. Un servidor en Rust con SQLite, una web para celular y computador, y una app para Android. El [plan](docs/plan.md) explica las decisiones y las etapas.

## Instalar en la Raspberry

Necesitas Docker en la Raspberry (Raspberry Pi OS de 64 bits) y esta carpeta.

```sh
docker compose up -d --build
docker compose logs keel
```

Abre `http://RASPBERRY:8080` y crea tu contraseña con el código que aparece en los registros. Quien lo hace primero es el administrador.

Si otro servicio ya usa el puerto 8080, crea un archivo `.env` junto a `compose.yaml` con el que prefieras, por ejemplo `KEEL_LOCAL_PORT=8095`.

No abras ese puerto en el router. Sin HTTPS, la contraseña viaja sin cifrar dentro de tu red.

Para construir en otro computador, usa `docker buildx build --platform linux/arm64 -t keel --output type=docker,dest=keel.tar .`, copia `keel.tar` y `compose.yaml`, y en la Raspberry ejecuta `docker load -i keel.tar` y `docker compose up -d`.

## Varios usuarios

Cada persona tiene sus cuentas, su Banker y sus copias, en una base de datos aparte. No se comparte nada, y el administrador no ve las finanzas de los demás en Keel. Eso sí: quien administra la Raspberry puede leer sus archivos.

El administrador invita en Ajustes → Sistema → Usuarios. Keel muestra un código de un solo uso que vence a los 7 días. Con él, la otra persona elige «Tengo un código» al entrar y crea su contraseña. Ahí mismo el administrador puede dar otro código a quien olvidó la suya, o desactivar a alguien: pierde el acceso y Keel deja de registrar sus programados, pero sus datos se conservan.

En «Mi cuenta», cada quien cambia su nombre y su contraseña, y ve y cierra las sesiones de sus celulares y navegadores.

Dos personas pueden usar el mismo navegador, una después de la otra. Al cambiar de usuario no se ve lo que guardó el anterior. Lo que dejó por enviar espera en ese navegador hasta que vuelva a entrar.

Si vienes de una versión de un solo usuario, al actualizar pasas a ser el administrador, con el nombre `admin`, y tu contraseña, tus sesiones y tus datos siguen igual. Keel guarda antes una copia completa, `before-users-…`. Para volver a la versión anterior basta con poner su imagen: abre la misma base, con lo que hayas registrado después. Los demás usuarios quedan guardados, sin acceso.

## HTTPS

Hace falta para instalar Keel en el celular y abrirlo sin red. No necesitas abrir puertos ni publicar el nombre.

1. Ten en tu proxy un certificado para ese nombre. Puede ser de una autoridad propia, y entonces instalas su certificado raíz en cada dispositivo. O uno público pedido por DNS-01, que no pide instalar nada, pero deja el nombre en los registros públicos de certificados.
2. En tu DNS interno, apunta `keel.example.com` a la IP local de la Raspberry.
3. Junto a `compose.yaml`, crea `compose.override.yaml`. Git lo ignora. Con Traefik, en una red de Docker llamada `proxy`:

```yaml
services:
  keel:
    ports: !reset []
    environment:
      KEEL_HTTPS: "1"
    networks: [proxy]
    labels:
      - "traefik.enable=true"
      - "traefik.docker.network=proxy"
      - "traefik.http.routers.keel.rule=Host(`keel.example.com`)"
      - "traefik.http.routers.keel.entrypoints=websecure"
      - "traefik.http.routers.keel.tls=true"
      - "traefik.http.services.keel.loadbalancer.server.port=8080"

networks:
  proxy:
    external: true
```

Con `KEEL_HTTPS` en 1 solo se puede entrar por HTTPS.

## Actualizar

Repite `docker compose up -d --build`. Si la base cambia de versión, Keel guarda antes una copia en `backups/`, dentro del volumen de datos.

## Importar

En Ajustes → Datos, «Importar movimientos» recibe:

- Extractos en PDF de Nequi, Nu Cuenta, tarjeta Nu, RappiCuenta, RappiCard y Davivienda, sueltos o en un ZIP. Se leen en el navegador. El archivo y su contraseña no salen del dispositivo; al servidor llega el texto.
- El ZIP que exporta Actual Budget. Si agregas también los extractos, cada cuenta entra hasta la fecha del último.
- CSV de cualquier banco. Puedes guardar las columnas como plantilla.
- El CSV que exporta Cashew, solo para traer sus categorías y subcategorías.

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

## Hablar con el Banker

El Banker es un asistente opcional. Le cuentas por texto, foto o nota de voz qué compraste y arma el movimiento; nada se guarda hasta que lo confirmas. Si después quieres corregirlo, díselo en la misma conversación. También responde preguntas sobre tus finanzas.

1. Crea una clave en la página de tu proveedor: OpenAI, Anthropic u otro compatible con OpenAI. El uso lo cobra el proveedor.
2. En Ajustes → Banker, elige proveedor y modelo, pega la clave y pon un tope mensual. Al llegar al tope, el Banker se detiene hasta que decidas seguir.

Lo que escribes, las fotos, los audios y las cifras que consulta para responder salen hacia ese proveedor. Keel borra las fotos y los audios después de leerlos. Las conversaciones se quedan en Keel hasta que las elimines o venza el plazo que elijas. El micrófono del navegador necesita [HTTPS](#https).

Keel solo envía a proveedores conocidos. Para permitir otro, por ejemplo un modelo en tu red, escribe su dirección en `KEEL_PROVIDERS` en `compose.yaml`; si son varias, sepáralas con espacios.

### Desde Discord

El bot es de tu Keel y solo le responde a quien le escriba el código que muestra Keel. No hay que abrir puertos.

Hay un solo bot para todos y lo configura el administrador. Los demás solo hacen los dos últimos pasos: piden su código con «Vincular mi cuenta» y, si no comparten ya un servidor con el bot, lo agregan a uno. A cada uno le responde sobre sus finanzas.

1. En el [portal de desarrolladores de Discord](https://discord.com/developers/applications), crea una aplicación. En «Bot», genera el token. No actives ninguno de los permisos especiales («Privileged Gateway Intents»).
2. En Ajustes → Banker, pega el token.
3. Abre el enlace que aparece para agregar el bot a un servidor tuyo; puede ser uno donde solo estés tú.
4. Mándale por mensaje privado el código que muestra Keel.

Lo que hables con el bot queda también en Discord.

### Las claves y las copias

La clave del proveedor y el token del bot se guardan cifrados. El secreto que los abre está en `secret.key`, junto a la base, y no va en las copias. Si restauras una copia en otra instalación, escríbelos de nuevo. Lo demás se recupera igual.

## Usar sin conexión

Para instalar Keel en Android, con [HTTPS](#https):

1. Si usas una autoridad propia, instala su certificado raíz en los ajustes de seguridad de Android, como certificado de CA.
2. Conecta el celular a tu red o a tu VPN y abre la dirección de Keel en Chrome.
3. Inicia sesión y espera a que Ajustes → Sistema diga «Listo para abrir sin conexión».
4. En el menú de Chrome, elige «Agregar a la pantalla principal» y luego «Instalar».

Si la dirección no abre, revisa que «DNS privado», en los ajustes de red de Android, esté en automático o desactivado: con un proveedor fijo no se usa el DNS de tu casa.

Desde ahí abre aunque no haya red: ves los últimos datos y registras. Lo que registres se envía solo, una vez, cuando Keel esté abierto y vuelva la conexión.

Sin HTTPS no se puede instalar ni abrir sin red. Si la red se cae con Keel ya abierto, también puedes seguir registrando.

Cada dispositivo guarda una copia de lo último que viste. Usa bloqueo de pantalla y cierra sesión en los que no sean tuyos: eso la borra. Si tienes movimientos por enviar, esos se quedan en el dispositivo hasta que vuelvas a entrar en él.

## App de Android

Necesita Android 15 o posterior y la misma versión que el servidor.

1. Descarga el APK de la [última versión](https://github.com/CReies/keel/releases/latest), ábrelo y permite instalarlo.
2. Escribe la dirección con la que abres Keel, tu usuario y tu contraseña. Si te invitaron, toca «Tengo un código» y crea tu contraseña.
3. Crea un PIN de cuatro números para abrirla. En Ajustes puedes sumar la huella o el rostro, cambiarlo o quitarlo.

Si usas una autoridad de certificados propia, instala antes su certificado raíz en Android. Fuera de casa, conecta tu VPN.

Mantén pulsado el icono para llegar directo a «Registrar»; arrástralo a la pantalla de inicio si lo quieres siempre a mano. También hay un widget con Gasto, Ingreso, Transferir y Banker: ponlo desde Ajustes o desde los widgets de tu pantalla de inicio. Tiene cuatro estilos; dos toman los colores de tu fondo. Lo que registres sin conexión se envía solo cuando vuelva, aunque la app esté cerrada.

Si olvidas el PIN, la app te deja entrar con tu contraseña y crear otro. Si en el celular entra otra persona, no ve nada de lo tuyo, y lo que dejaste por enviar espera a que vuelvas. Para actualizarla, instala el APK nuevo encima.

En Ajustes → Avisos y seguridad, «Avisos del banco» le permite leer las notificaciones de Nu y Rappi. La primera vez de cada comercio te pregunta qué fue; los siguientes los guarda solo y te avisa. Como el APK no viene de una tienda, Android pide antes «Permitir ajustes restringidos», en los tres puntos de la información de la app.

La app también puede avisarte el día antes de que venza un pago. Se activa en «Debo pagar pronto», en la primera pantalla, o en Ajustes → Avisos y seguridad.

Desde Ajustes también puedes importar extractos y archivos CSV, exportar, descargar copias y configurar el Banker. Los PDF se abren en el celular: el archivo y su contraseña no salen de él.

Si pierdes el celular, ciérrale la sesión en la web o en la app de otro celular, en Ajustes → Mi cuenta.

Cada cambio en `android/` se compila y se prueba en GitHub Actions. De ahí sale «Keel prueba», que se instala aparte de la app real. Para publicar una versión, sube una etiqueta `vX.Y.Z` igual a la versión de `Cargo.toml`. Se firma con dos secretos del repositorio: `KEEL_KEYSTORE_BASE64`, el almacén de la clave con el alias `keel`, y `KEEL_KEYSTORE_PASSWORD`.

## Exportar

En Ajustes → Datos, «Exportar movimientos» descarga todos en un CSV para Excel u otra hoja de cálculo. Para sacar solo una parte, filtra en Movimientos y elige «Exportar a CSV»; en el celular está dentro de Filtros.

Hay una fila por cada cuenta que toca un movimiento, así que una transferencia ocupa dos. Si sumas las filas de una cuenta, obtienes su saldo, sin lo que se gana o se pierde invirtiendo. El CSV no sirve para restaurar: para eso están las copias.

## Copiar y restaurar

Una copia tiene todas las finanzas de una persona y sus conversaciones con el Banker. No lleva su contraseña. Keel guarda una cada día y otra antes de importar o deshacer. Conserva las 7 más recientes, la última de cada una de 4 semanas y de cada uno de 12 meses. En Ajustes → Datos puedes hacer una en el momento y descargarla.

Las copias quedan en `/data/backups`, en el mismo disco que la base: ahí las del administrador, en `users/` las de cada uno de los demás y en `system/` la de los usuarios, con sus contraseñas cifradas. Para que sobrevivan a un daño del disco, monta una carpeta de otro y apunta `KEEL_BACKUPS` a ella. `compose.yaml` trae el ejemplo. La carpeta debe pertenecer al usuario 10001.

Para restaurar una copia, también en una instalación nueva, déjala junto a `compose.yaml` y ejecuta:

```sh
chmod 644 keel-2027-03-01.db
docker compose stop
docker compose run --rm -v ./keel-2027-03-01.db:/copy.db:ro keel restore /copy.db
docker compose up -d
```

Así vuelve a la cuenta del administrador. Para otra persona, escribe su nombre al final: `keel restore /copy.db Alex`. Debe existir: invítala antes o restaura primero la copia de `system/`, con el mismo comando y sin nombre.

Si ya había datos, Keel guarda antes una copia de ellos, y cada quien entra con la contraseña que tenía. En una instalación nueva, el administrador crea la suya con el código de los registros. Las copias de cuando Keel tenía un solo usuario también sirven, y esas sí traen su contraseña.

## Olvidé la contraseña

El administrador puede darle un código nuevo a cualquier otro, en Ajustes → Sistema → Usuarios. Para el administrador:

```sh
docker compose run --rm keel reset-password
```

Cierra todas sus sesiones y muestra un código para crear otra. Con un nombre al final sirve para cualquiera. Los datos no cambian.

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

Para medir con muchos movimientos inventados, arranca un Keel vacío y ejecuta `node e2e/volume.ts http://127.0.0.1:8080 CÓDIGO` en `web`. No lo uses en tu instalación: la llena.

Las pruebas y maquetas usan solo datos inventados. Ningún dato real va al repositorio.
