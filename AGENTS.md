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
| `crates/infrastructure/src/plugins` | Abrir, comprobar y ejecutar plugins | Nada de un banco en particular: eso va en su plugin |

**Web.** `web/src/features/<funcionalidad>`; `pnpm lint` revisa lo que cada capa puede importar.

| Carpeta | Qué lleva |
|---|---|
| `model` | Reglas puras, sin React |
| `services` | Llamadas a la API |
| `facades` | Hooks que unen datos y estado |
| `ui` | Recibe datos y avisa lo que pasa |
| `containers` | Une `facades` con `ui` |

Lo que usan dos funcionalidades va en `web/src/shared`. El arranque y las rutas, en `web/src/app`.

**App.** `android/app/src/main/kotlin/io/creies/keel/<funcionalidad>`, con `domain` (reglas), `data` (API y base local) y `ui` (pantallas y sus `ViewModel`). Lo común va en `core`.

## Al escribir

- Código, comentarios y commits en inglés. Lo que ve la persona, en español.
- Dinero en centavos enteros; tasas y unidades como decimal exacto. Nunca coma flotante.
- La moneda, la zona horaria y la forma de escribir los números salen de la región de cada persona. No se dejan fijas.
- Los tipos de `web/src/api/types` se generan al correr las pruebas de Rust. No se editan a mano.
- Datos inventados en código, pruebas y ejemplos. El repositorio es público.

## Antes de terminar

```sh
cargo fmt --all --check && cargo clippy --locked --all-targets -- -D warnings && cargo test --locked
cd web && pnpm lint && pnpm test && pnpm build && pnpm budget
```

La app se compila y se prueba en GitHub Actions (`android.yml`).
