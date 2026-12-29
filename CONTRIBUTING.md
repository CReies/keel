# Aportar a Keel

Gracias por querer ayudar. Keel guarda finanzas de personas: importa más que sea correcto y claro que tener mucho.

## Avisar de un error o proponer algo

Abre un [issue](https://github.com/CReies/keel/issues) con:

- qué hiciste, qué esperabas y qué pasó;
- la versión (Ajustes → Sistema) y si fue en la web o en la app;
- capturas, si ayudan, **con datos inventados**.

Si es un problema de seguridad, no abras un issue: usa [«Report a vulnerability»](https://github.com/CReies/keel/security/advisories/new), que es privado.

## Un banco, una fuente de precios o una mascota

Van en [keel-plugins](https://github.com/CReies/keel-plugins/blob/main/docs/empezar.md), con su propia guía. Aquí no entra código de un banco en particular.

## Cambiar el código

1. Si es grande, cuéntalo antes en un issue: evita trabajo perdido.
2. Lee [AGENTS.md](AGENTS.md): dónde va cada archivo y cómo se escribe. Los motivos están en [docs/plan.md](docs/plan.md).
3. Prepara el equipo como dice [Desarrollo](README.md#desarrollo).
4. Agrega una prueba que falle sin tu cambio.
5. Comprueba lo mismo que GitHub, con los comandos de [«Antes de terminar»](AGENTS.md#antes-de-terminar).
6. Abre el pull request y explica qué cambia para quien usa Keel. Con capturas, si se ve.

## Lo que no puede faltar

- **Nada real.** Ni extractos, ni nombres, ni cuentas, ni montos tuyos, tampoco en los commits ni en las capturas.
- **Lo de otros, con permiso.** Código, dibujos, tipografías y datos solo con una licencia compatible con la AGPL. Sin logos de bancos ni de otras marcas.
- **Dependencias, las menos posibles**, con versión exacta. Al cambiarlas, corre `pnpm notices` en `web`: actualiza los avisos que Keel muestra en Ajustes → Sistema → Licencias.
- **Datos que se conservan.** Una versión nueva abre lo que guardó la anterior. Las migraciones publicadas no se editan.

Lo que aportes se publica con la licencia de Keel, la [AGPL 3.0 o posterior](LICENSE). Conservas tu autoría.
