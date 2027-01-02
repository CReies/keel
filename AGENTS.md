# Reglas para trabajar en Keel

Para personas y agentes. La arquitectura y sus motivos están en [README.md](README.md#arquitectura) y [docs/plan.md](docs/plan.md).

## Modularidad

- **Cada archivo, en su sitio.** Antes de crear uno, mira en qué capa y en qué funcionalidad va. Si ya hay un lugar para eso, úsalo.
- **Un archivo, un asunto.** Si para describirlo hace falta «y también», son dos.
- **Archivos y clases cortos.** Hasta 250 líneas. Al pasar de ahí, se parte por asuntos, no por tamaño: `region.rs` lleva los casos de uso y `region/countries.rs`, los países.
- **Funciones que se lean de una mirada.** Pocos niveles: 3 en la web y la app, 4 en Rust.
- **Las pruebas largas van aparte:** `modulo/tests.rs` en Rust, `nombre.test.ts` en la web, `src/test` en la app.
- Hay archivos anteriores que pasan del límite. No los hagas crecer: lo nuevo va en su propio módulo.
- No partas lo que se entiende junto solo por cumplir un número. Tampoco crees capas o abstracciones para un único uso.

## Dónde va cada cosa

**Servidor.** Las dependencias van hacia adentro: `infrastructure` → `application` → `domain`.

| Carpeta | Qué lleva | Qué no |
|---|---|---|
| `crates/domain` | Reglas puras | Base de datos, HTTP, reloj |
| `crates/application` | Casos de uso y puertos, por área | HTTP, SQL |
| `crates/infrastructure/src/http` | Leer la petición y llamar al caso de uso | Reglas |
| `crates/infrastructure/src/sqlite` | Los puertos, sobre SQLite | Reglas |
| `crates/infrastructure/migrations` | Un archivo por cambio. Los publicados no se editan | |
| `crates/infrastructure/src/http/routes.rs` | Las rutas que también responde el navegador | Lo que necesita un servidor: va en `web.rs` |
| `crates/device` | Keel sin servidor, en el navegador o en el celular: las rutas sobre sus archivos y lo que comparten los dispositivos. Usa `infrastructure` sin `server` | Reglas |
| `crates/browser` | La puerta de la página a `crates/device`, y los archivos del navegador | Reglas |
| `crates/vault` | Cifrar lo que sale del dispositivo: la llave, la frase y el código de recuperación | Guardar o enviar archivos |
| `crates/infrastructure/src/plugins` | Abrir, comprobar y ejecutar plugins | Nada de un banco en particular: eso va en su plugin |

**Web.** `web/src/features/<funcionalidad>`; `pnpm lint` revisa lo que cada capa puede importar.

| Carpeta | Qué lleva |
|---|---|
| `model` | Reglas puras, sin React |
| `services` | Llamadas a la API |
| `facades` | Hooks que unen datos y estado |
| `ui` | Recibe datos y avisa lo que pasa |
| `containers` | Une `facades` con `ui` |

La edición sin servidor vive en `web/src/infrastructure/local` y se construye con `pnpm build:local`; lo que no aplica en ella se oculta con `isLocal`. La sincronización entre dispositivos está en `web/src/infrastructure/drive`; el cliente de Google llega al construir, en `VITE_GOOGLE_CLIENT`.

Lo que usan dos funcionalidades va en `web/src/shared`. El arranque y las rutas, en `web/src/app`.

**App.** `android/app/src/main/kotlin/io/creies/keel/<funcionalidad>`, con `domain` (reglas), `data` (API y base local) y `ui` (pantallas y sus `ViewModel`). Lo común va en `core`.

## Al escribir

- Código, comentarios y commits en inglés. Lo que ve la persona se escribe en español dentro de `tr("…")` y se traduce en `languages`.
- Dinero en centavos enteros; tasas y unidades como decimal exacto. Nunca coma flotante.
- La moneda, la zona horaria y la forma de escribir los números salen de la región de cada persona. No se dejan fijas.
- Los tipos de `web/src/api/types` se generan al correr las pruebas de Rust. No se editan a mano.
- Cada tipo va en la carpeta de su funcionalidad, con los nombres de `web/src/features` (lo que es de todas, en `shared`): `#[ts(export, export_to = "accounts/")]`.
- Datos inventados en código, pruebas y ejemplos. El repositorio es público.

## Idiomas y países

El texto en español que está en el código es la clave de sus traducciones. Los de la web y la app se comparten.

| Archivo | Qué lleva |
|---|---|
| `languages/<código>/<parte>.json` | Textos de la web y la app, por funcionalidad |
| `languages/<código>/plurals.json` | Lo que se cuenta, con las formas de cada idioma |
| `languages/<código>/dates.json` | Cómo escribe las fechas la app |
| `languages/<código>/server.json` | Lo que dicen el servidor, el Banker y los bots |
| `languages/<código>/categories.json` | Las categorías con las que se empieza |

- **Frases completas.** Nada de unir trozos: cada caso es una frase, con sus valores como `{amount}`. Lo que se cuenta va con `pluralize`.
- **En la web,** `rich` pone un componente en el lugar de un valor. Fechas, países y orden usan `locale`.
- **Un texto nuevo:** `pnpm texts --write` deja lo que falta en `languages/pending.json`. Tradúcelo ahí y `pnpm texts --take` lo pone en su lugar.
- **Un idioma nuevo:** crea su carpeta con `server.json`, `categories.json`, `dates.json` y `plurals.json`, y agrégalo en `crates/application/src/language.rs`, `web/src/shared/language` (`languages.ts` y `load.ts`) y, en la app, `core/language/Language.kt`, `res/xml/locales.xml`, `res/values-<código>` y `localeFilters`. Después, `pnpm texts --write` pide el resto.
- **Un país nuevo:** una línea en `crates/application/src/region/countries.txt`.

## Versiones

Desde la 1.0.0 se sigue el versionado semántico al pie de la letra:

| Cambio | Sube | Ejemplo |
|---|---|---|
| Arreglos y ajustes pequeños, como el del calendario | El parche | 1.0.1 |
| Funciones nuevas que no rompen nada | La menor | 1.1.0 |
| Algo que le deja de funcionar a quien ya usa Keel | La mayor | 2.0.0 |

Lo que no se repite: el arreglo de la gata cálica salió como 0.19 y debió ser la 0.18.1.

Cada versión lleva el mismo número en `Cargo.toml` y en su etiqueta `vX.Y.Z`.

## Ramas

- `main` lleva lo publicado y `develop`, lo que va para la siguiente versión. Son las únicas que se quedan.
- Lo nuevo sale de `develop` en una rama corta, vuelve a `develop` y se borra al fusionarla. Las dependencias también llegan ahí.
- Para publicar, `develop` pasa a `main` con las pruebas en verde y se etiqueta.

## Antes de terminar

```sh
cargo fmt --all --check && cargo clippy --locked --all-targets -- -D warnings && cargo test --locked
cargo clippy --locked -p keel-device --all-targets -- -D warnings && cargo test --locked -p keel-device
cd web && pnpm lint && pnpm texts && pnpm test && pnpm build && pnpm budget
```

La app se compila y se prueba en GitHub Actions (`android.yml`).
