# Revisión legal

Revisión técnica con evidencia, no asesoría legal ni certificado de cumplimiento. Hecha el 28 de diciembre de 2026 para la versión 1.0.0, sobre el código.

## Qué se publica

El proyecto publica **código, una imagen y un APK**. No ofrece un servicio: no hay registro público, ni servidores del proyecto, ni cobros. Keel no manda nada a quien lo desarrolla. Cada quien lo instala en su equipo y decide a quién invita.

- **Quien usa Keel solo para sí o en su casa:** en Colombia, la [Ley 1581 de 2012](http://www.secretariasenado.gov.co/senado/basedoc/ley_1581_2012.html), artículo 2, literal a, deja fuera las bases de datos de «ámbito exclusivamente personal o doméstico», salvo que se vayan a suministrar a terceros.
- **Quien da acceso a otras personas por fuera de eso:** decide sobre los datos y puede ser el responsable del tratamiento (artículo 3, literal e). Le tocan los deberes de su país. Keel no los cumple por esa persona.

No se supuso ningún otro país: quien lo opere debe revisar el suyo.

## Resultado

| Tema | Estado | Evidencia |
|---|---|---|
| Decir qué sale del servidor y cómo evitarlo | Cumplido (recomendación) | «Privacidad» en el README; avisos en Ajustes → Banker, Discord y Telegram |
| Rastreo, analítica y publicidad | No aplica | No hay código que lo haga; la política de la página solo permite el propio servidor (`web/e2e/policy.spec.ts`) |
| Cookies | Solo las necesarias | Sesión y navegador conocido, las dos `HttpOnly` y `SameSite=Strict` |
| Lectura de notificaciones y micrófono en la app | Cumplido (recomendación) | Apagada al instalar; la persona la activa y elige las aplicaciones |
| Obtener y borrar lo propio | Cumplido (recomendación) | Exportar, copias y borrado de datos en Ajustes → Datos |
| Licencia de Keel y su código | Cumplido | AGPL en `LICENSE`; enlace al código en Ajustes → Sistema (artículo 13 de la licencia) |
| Avisos de terceros | Cumplido | `web/public/licencias.txt`, también dentro de la app; GitHub comprueba que esté al día |
| Datos abiertos de la Superintendencia Financiera (CC BY-SA 4.0) | Cumplido | Fuente, licencia y fecha junto a los precios |
| Marcas de bancos y otras | Cumplido | Solo nombres, para decir qué se lee; sin logos |

## Sin comprobar

- Los deberes concretos de quien opere Keel para otras personas: dependen de su caso y de su país.
- Los decretos que reglamentan la Ley 1581 y las reglas de otros países: no se revisaron, porque el proyecto no opera un servicio.
- Las condiciones de cada proveedor de IA, de Discord y de Telegram: las acepta quien los configura.

## Conclusión

Sin impedimentos encontrados para publicar el código, la imagen y el APK, dentro de lo revisado.

Hay que repetir esta revisión antes de ofrecer un Keel abierto al público, cobrar, publicar en Play Store, agregar analítica o mandar datos a un destino nuevo.
