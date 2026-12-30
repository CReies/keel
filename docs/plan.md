# Keel: plan

Servicio autoalojable de finanzas personales, para una o varias personas que no comparten nada. Corre en un solo contenedor, también en equipos modestos. Los ejemplos de este repositorio usan datos inventados.

## Arquitectura

| Parte | Decisión | Motivo |
|---|---|---|
| Reglas | Crate `keel-domain`: Rust puro, sin base de datos, HTTP ni reloj | Se prueba solo. La fecha siempre llega como parámetro |
| Casos de uso | Crate `keel-application`: pide lo que necesita por puertos | Se prueban sin base de datos ni red |
| Servidor | Crate `keel-infrastructure`: Axum, Tokio y SQLite (WAL) en un binario | Un proceso, poca memoria |
| Web | React, Vite, TypeScript y TanStack Query | Los tipos de la API se generan desde Rust |
| Sin conexión | PWA con Workbox y Dexie. El dispositivo guarda la orden y el servidor aplica las reglas al recibirla | Las reglas se escriben una vez, sin llevar WebAssembly al celular |
| Android | Kotlin y Jetpack Compose, en `android/`. Habla con la misma API | Abre en frío en menos de un segundo, usa la cámara, el micrófono y la huella, y envía lo pendiente aunque esté cerrada |

Los módulos se organizan por área: cuentas, movimientos, tarjetas, CDT, inversiones, objetivos.

## Datos

- El dinero va en enteros de centavos. Tasas, cantidades y precios se guardan como decimal exacto en texto.
- Un **movimiento** agrupa **partidas** y cada partida afecta una cuenta. Una transferencia son dos partidas del mismo movimiento, así que no puede quedar a medias ni contarse como gasto.
- La **categoría** pertenece a la partida, para admitir compras divididas entre varias. Los impuestos por transacción (el 4x1000 en Colombia) son una partida aparte.
- Los saldos se calculan desde las partidas. Nunca se guardan.
- Cada movimiento nace con un identificador creado en el dispositivo. Repetir un envío no lo duplica.
- Los movimientos se ordenan por fecha, del día más reciente al más antiguo. Dentro del día aparece primero el último registrado en el servidor. Si coinciden en el mismo segundo, desempata el identificador.
- Cada registro lleva versión. Editar sobre una versión vieja se rechaza en lugar de pisar la nueva.
- Eliminar marca el movimiento y se puede deshacer.

## Idiomas: decisiones

- El español del código es la clave. Quien lee en español no descarga ni carga nada más.
- El idioma es de la persona y se guarda en Keel, para que también lo sepan el Banker y los bots. Quien ya usaba Keel sigue en español.
- Al cambiarlo, la página o la app se abren de nuevo: muchos textos se leen una sola vez.
- En Android lo guarda el sistema (idioma por app), así aparece en los ajustes del teléfono.
- Los títulos «Nota de voz» y «Foto» de las conversaciones se guardan en español y se traducen al mostrarlos.
- Donde la moneda pide género o caso, los otros idiomas usan su código (USD).
- Quedan fuera los países con monedas de tres decimales. Ahí se elige «Otro».

## País y monedas: decisiones

- Son de cada persona, no del servidor. Quien ya usaba Keel sigue en Colombia sin que se le pregunte; a quien llega nuevo se le propone lo que dice su dispositivo, y no cambia nada hasta que acepta.
- Todo monto se guarda en centavos, también en las monedas que no los usan: ahí no se muestran ni se piden. Quedan fuera las siete monedas con tres decimales.
- La moneda principal solo decide en qué se suman los totales. Cada movimiento conserva la de su cuenta.
- El impuesto por transacción se cobra en las cuentas de la moneda del país. Cambiarlo no toca lo registrado.
- Una tasa escrita a mano manda sobre la publicada de ese día.
- Antes de cambiar el formato de la base, Keel guarda una copia. Una versión anterior no abre la base nueva: para volver atrás hay que restaurar esa copia.

## Plugins: decisiones

- Los bancos no van en el núcleo. Un `.keel` es un ZIP con una ficha (`plugin.json`: productos, reglas de la tarjeta y de los avisos) y un WebAssembly que recibe el texto y devuelve el extracto en JSON.
- WebAssembly y no un programa aparte ni un guion: corre igual en cualquier equipo y no puede hacer nada que Keel no le dé. No se le da nada: sin importaciones, 64 MB de memoria y un tope de instrucciones. Se ejecuta con `wasmi`, un intérprete, que es más pequeño que un compilador y alcanza para leer texto.
- El servidor revisa lo que responde: fechas, montos, y que el producto sea de los que declara la ficha. Dos plugins no pueden leer el mismo producto.
- Los instala el administrador para todo el servidor. Viven en `system.db`, con su huella, y por eso van en las copias.
- La lista oficial es un `index.json` con la ficha y la huella de cada archivo. Solo se consulta cuando el administrador abre Plugins o el aviso de Importar.
- Uno propio se instala desde un archivo y no hace falta publicarlo.
- Los códigos de los productos no cambian: lo importado antes de que existieran los plugins sigue enlazado, y quien usaba un banco ve en Importar cuál le falta.
- Un plugin también trae cómo distinguir los avisos de su aplicación. La app los usa al marcarla, y desde ahí las reglas son de la persona.
- El extracto de una plataforma trae el efectivo, las operaciones y lo que había al final. Keel recalcula las unidades y avisa si no coinciden: no las corrige solo. Una venta de más unidades de las que conoce no entra.
- Los precios de un extracto no se guardan: el valor del día sale de la fuente o de la persona.
- Un plugin de precios no se conecta. Dice una dirección, Keel la consulta y le pasa la respuesta. Así Keel decide a dónde se conecta, y el plugin no puede mandar nada a otro lado.
- Solo se consultan los sitios de la ficha, que se aceptan al instalarlo. Una versión que pide otro se vuelve a aceptar. HTTPS, sin redirecciones y sin direcciones de una red privada, para que un plugin no alcance el router ni otros equipos de la casa.
- La clave de un sitio la pone Keel en la consulta y se guarda cifrada. El plugin no la recibe. Se borra si una versión nueva pregunta a otro sitio.
- El precio de una inversión sale de un solo sitio: un fondo público, un plugin o la persona.
- Una mascota también es un `.keel`, pero sin WebAssembly: la ficha y un PNG en tira, con cuadros de 32 × 26. No pasa por Plugins ni está en la lista oficial. Como no ejecuta nada, cada persona agrega la suya sin el administrador.

## Varios usuarios: decisiones

- Cada persona tiene su propia base de datos, con el mismo formato de siempre. Se comparó con una columna `user_id`: habría que agregarla a cada consulta, y un solo olvido mostraría lo ajeno; además obligaba a rehacer las tablas pensadas para una persona. Con bases separadas, copiar, restaurar o desactivar a alguien no toca a los demás. El costo es algo de memoria por persona.
- `system.db` guarda los usuarios, sus contraseñas, las sesiones, los bots y las direcciones de los modelos locales. Nunca finanzas.
- Una ruta no puede elegir la base: la recibe de la sesión. Sin sesión no hay base. Una prueba recorre todas las rutas declaradas con dos usuarios que usan los mismos identificadores, y falla si aparece una ruta nueva sin probar.
- La base del primer usuario se queda donde estaba y no cambia de formato, así que la versión anterior la puede volver a abrir.
- No hay registro abierto. El administrador invita con un código, y es uno solo.
- El límite de intentos es por usuario: los errores de uno no detienen a los demás.
- El dispositivo dice de quién son los datos que muestra. Si la sesión es de otro, el servidor rechaza la petición. Un navegador que no lo diga solo puede escribir como administrador: así una pestaña vieja, de cuando había un solo usuario, no envía lo suyo a la cuenta de otro.
- En la app, cada sesión tiene sus propias piezas de principio a fin y cada fila guardada tiene dueño. La lectura de notificaciones, el PIN, los recordatorios y el tema son de quien entró; el modo claro u oscuro y el widget, del celular.
- En el navegador, cada persona tiene su propia base sin conexión. Una página muestra a una sola persona en toda su vida: si entra otra, empieza de cero, y las demás pestañas también. Lo pendiente de cada quien espera a que vuelva. Lo que había de cuando Keel tenía un solo usuario solo lo toma el administrador.
- Cerrar sesión con movimientos por enviar ya no se bloquea: se avisa cuántos quedan esperando.
- Los precios públicos se consultan una vez para todos.
- Un solo bot de Discord y uno de Telegram. Cada cuenta de esos servicios queda unida a un solo usuario.
- Los ajustes van por categorías, cada una en su página. En el computador se ven la lista y la categoría a la vez.
- En ventanas anchas las páginas van centradas. Desde 1600 px, Movimientos y el Banker tienen el formulario fijo al lado: muestra lo que se elige y, si no hay nada elegido, sirve para registrar. Antes de perder algo sin guardar, pregunta.

## Decisiones de producto

- **Importación desde Actual Budget.** Lee el zip de exportación (`db.sqlite` y `metadata.json`) en una copia, sin modificarlo. Actual guarda cada transferencia como dos transacciones enlazadas, que aquí se unen en un movimiento. Las compras divididas pasan a ser varias partidas. Las cuentas que solo guardan una valoración (inversiones, CDT, dólares) se importan como saldo y luego pasan a su módulo.
- **Otras monedas.** Cada cuenta tiene la suya. Al convertir desde o hacia la moneda principal, la aplicación sugiere la tasa oficial y el usuario decide la tasa o lo que llegó.
- **Oro.** Es un fondo de inversión basado en oro y se maneja como los demás fondos.
- **Tarjetas.** Cada una muestra su cupo disponible con una barra que se acorta. Una vista suma los cupos de todas. Ver `maquetas/tarjetas.html`.
- **Acceso.** Keel sirve HTTP; HTTPS lo pone un proxy inverso delante de él.

## Importación y cuadre: decisiones

- Los extractos mandan. Cada cuenta entra hasta la fecha de su último extracto; lo posterior queda por fuera.
- La vista previa ejecuta la importación completa en una transacción y la revierte. Lo que se ve es lo que entra.
- El texto de los PDF se extrae en el navegador. El servidor recibe renglones, nunca el archivo ni su contraseña.
- De las tarjetas entran las filas nuevas de cada extracto. Una compra que sigue en cuotas aparece en varios y se guarda una sola vez.
- Cerrar una fecha guarda el saldo real. Si algo anterior cambia, la cuenta lo avisa y dice qué cambió.
- Un ajuste corrige el saldo y no cuenta como gasto ni como ingreso.

## Tarjetas: supuestos configurables

Cada tarjeta guarda sus propias reglas. Una tarjeta nueva empieza con estas:

- Una compra hecha el mismo día del corte entra en ese corte.
- En compras con interés, la primera cuota cobra un mes completo sobre el capital. El interés se redondea al peso.
- El residuo de dividir en cuotas va en la última.
- La mora usa su propia tasa. Si falta, la aplicación la pide.
- Un excedente abona a las cuotas más lejanas, salvo que el usuario elija la compra.
- Los valores del extracto real mandan. Keel muestra su cálculo y la diferencia, y sigue desde lo que dice el extracto.
- Una compra a cuotas nunca se oculta. Si el extracto siguiente no encuentra su movimiento porque la fecha es otra, usa el que ya enlazó un extracto anterior. Sin movimiento, sale con el nombre del extracto.
- Los intereses y cargos calculados no son gasto hasta registrarlos. Los del extracto entran con la importación.

El método de interés, el primer cobro, el redondeo de las cuotas y el destino de los excedentes cambian según el emisor. Los plugins de los bancos configuran esas reglas al importar el primero. Las tarjetas sin plugin se configuran a mano y sus movimientos entran por CSV.

## Programados: decisiones

- Las fechas se calculan siempre desde la primera, no desde la anterior: un 31 pasa por el 28 de febrero y vuelve al 31. Desde un mes corto se puede elegir «siempre el último día».
- Cada fecha se resuelve una vez: registrada, enlazada a un movimiento que ya existía, omitida o en pausa. La base de datos impide una segunda.
- Lo automático se registra con la fecha que le tocaba, al arrancar y cada 5 minutos. Los días apagados se recuperan solos.
- Ante la duda, pregunta en vez de registrar: si hay un movimiento parecido a 5 días o menos, si la cuenta ya está cuadrada hasta después o si está archivada.
- El precio tiene historial por fecha. Cambiarlo, pausar o cancelar solo afecta lo que viene. Al reanudar no se cobra lo que pasó en medio.
- Si el extracto trae el cobro con otro monto, avisa y deja elegir el del extracto, que pasa a ser el precio nuevo.
- Lo que se carga a una tarjeta aparece en el calendario, pero no suma en «por pagar»: se paga con la tarjeta.
- El pago de una tarjeta no se programa: sale de sus cortes. Los cortes futuros son estimados con lo comprado hasta hoy.
- En la web, los avisos se ven dentro de Keel. La app de Android además recuerda en el celular lo que se paga a mano.

## Inversiones: decisiones

- Las partidas de una cuenta de inversión son solo el dinero que entra y sale de ella. Su efectivo y su valor se calculan aparte, con lo que tiene. Así lo ya cuadrado no cambia.
- Lo que se gana o se pierde invirtiendo se ve en Inversiones y en el patrimonio, no en los ingresos del mes. Sacar el dinero es una transferencia.
- **CDT.** Interés compuesto con la tasa efectiva anual. Con año de 360 días, los meses completos cuentan 30. Vale el capital más el interés neto que falta por recibir, y deja de crecer al vencer.
- Los intereses y el vencimiento se confirman con lo que de verdad se recibió, una sola vez cada uno. Renovar usa ese dinero y deja en efectivo lo que sobre.
- Si un extracto ya trajo ese dinero, Keel lo avisa en vez de contarlo dos veces.
- **Fondos y acciones.** Costo promedio, con comisiones. Ninguna venta puede superar lo que había ese día.
- El precio es el más reciente entre el publicado, el escrito a mano y el de la última operación. Uno escrito a mano nunca se reemplaza.
- En otra moneda, la ganancia en la moneda principal se separa entre lo que hizo la inversión y lo que hizo la moneda. Si falta una tasa, no se inventa.

## Objetivos, presupuestos y préstamos: decisiones

- **Objetivos.** Asignar no mueve dinero: dice qué parte de una cuenta es para qué. Puede ser un monto o un porcentaje, en varias cuentas de la misma moneda. Las tarjetas y los préstamos no guardan ahorro.
- Una cuenta nunca reparte más de lo que vale. Asignar de más se rechaza. Si después el saldo baja, primero se cubre el fondo de emergencia, luego lo que tiene la fecha más cercana y al final lo que no tiene fecha. Al que le falte, Keel se lo dice.
- El fondo de emergencia se mide en meses de gastos, con el promedio de hasta 6 meses completos. Hay uno por moneda.
- Un objetivo puede tener etapas antes de la meta: meses en el fondo de emergencia, montos en los demás. Las de meses se recalculan si cambia la meta, y las que ya no quedan antes de ella desaparecen. El fondo dice para cuánto alcanza, en días si es menos de un mes.
- Terminar un objetivo registra la compra, enlaza una que ya estaba o no compra nada, y suelta su dinero. Al volver a abrirlo no recupera lo que ya tomó otro.
- **Presupuestos.** Un tope mensual por categoría que sigue vigente hasta cambiarlo. Cambiarlo no toca los meses anteriores y lo que sobra no pasa al siguiente.
- El tope de una subcategoría es parte del de su categoría principal, y entre todas no pueden superarlo.
- **Préstamos.** Cada uno es una cuenta cuyo saldo es lo que falta, así entra solo en el patrimonio. Prestar, recibir y abonar son transferencias. Solo los intereses son gasto o ingreso.
- Un movimiento ya importado se convierte en el desembolso o en el abono, sin registrarlo otra vez. Al quitarlo vuelve a ser lo que era, con su categoría. Si se escribe uno igual a mano, Keel avisa.
- La tasa es opcional y solo sugiere el interés del abono. Manda lo que cobró quien prestó.
- La cuota de un préstamo se escribe o se deduce del abono que más se repite, y Keel dice cuándo la dedujo. Las que faltan cuentan el interés: el de la tasa o, sin ella, en la proporción del último abono que tuvo.
- «Cuotas» (`/cuotas`) junta las compras a cuotas de las tarjetas y los préstamos que se deben. No tiene API propia: usa las de tarjetas y préstamos.
- Una cuota programada hacia el préstamo cuenta en «por pagar». Si no hay ninguna, sale la fecha en que termina.

## Panel: decisiones

- El orden es fijo: cuánto tengo, qué debo pagar pronto, cómo voy. Junto a lo que se debe pagar sale cuánto queda en las cuentas después.
- El periodo es un mes, un año o unas fechas, y se compara con el anterior de igual duración o con el mismo de un año antes. Si está en curso, los dos llegan hasta el mismo día.
- El periodo va en la dirección de la página: volver atrás regresa al mismo.
- Los gráficos se leen moviéndose sobre ellos, tocándolos o con las flechas. Lo elegido se escribe debajo, con el enlace a sus movimientos, y cada uno tiene su tabla.
- El patrimonio de cada mes se calcula con los movimientos, precios, ventas y cierres conocidos hasta ese día. Cada moneda va por separado.

## Categorías: decisiones

- Hay dos niveles. El panel agrupa por categoría principal, y al entrar en una se ven sus subcategorías y lo que está directamente en ella.
- Barras y torta muestran las mismas cifras. La elección se recuerda en cada dispositivo.
- La torta tiene hasta cinco porciones y «Otras». Al lado siempre están el nombre, el porcentaje y el monto, y hay una tabla.
- Una categoría en la que las devoluciones superan los gastos sale aparte y sin porcentaje. Los porcentajes de las demás suman 100.
- Una categoría se puede mover, salvo si tiene subcategorías, si es la del 4x1000 o si su tope no cabe en el de la nueva principal. Los meses anteriores se ven con la nueva agrupación; ningún movimiento ni saldo cambia.
- Del CSV de Cashew entran solo las categorías que se elijan, nunca sus movimientos.

## Sin conexión: decisiones

- Cada gasto nace con su identificador en el dispositivo y el servidor guarda cada identificador una sola vez. Por eso reenviarlo, incluso desde dos pestañas, no lo repite.
- Solo se registra sin conexión. Editar o eliminar lo que ya está en Keel necesita conexión; lo que está por enviar sí se corrige y se descarta.
- Los saldos ya incluyen lo que está por enviar. Los gastos del mes, los presupuestos y los objetivos lo suman al enviarse, y el panel lo dice.
- Si lo corregido aquí ya había llegado y nadie lo tocó allá, gana la corrección. Si se cambió en los dos lados, Keel muestra ambos y se elige.
- Lo que el servidor rechaza queda en «Por enviar» con el motivo, para corregirlo o descartarlo.
- El dispositivo guarda lo último visto y los 400 movimientos más recientes, sin cifrado propio: los protege el bloqueo del celular. Cerrar sesión, o que venza, borra todo menos lo que está por enviar.
- Se envía con Keel abierto: al volver la red, al abrirlo y cada 15 segundos mientras falte algo.

## App de Android: decisiones

- Se instala con un APK, sin tienda. La app y el servidor comparten versión, escrita solo en `Cargo.toml`; si no coinciden, la app lo dice.
- Sigue las reglas de «Sin conexión», pero además envía con la app cerrada, en cuanto hay red. Si Keel tarda más de 2,5 s en guardar, el formulario no espera: queda por enviar.
- Actualizar la app nunca toca lo que está por enviar.
- Lo guardado va en el SQLite del sistema, con dos tablas, sin biblioteca de base de datos: arranca antes y hay menos que mantener.
- La llave de la sesión se cifra con el chip seguro del celular. La sesión vence a los 90 días sin uso y se cierra desde los ajustes de la web. La contraseña no se guarda.
- Al abrir pide un PIN propio de cuatro números, y otra vez tras un minuto fuera. La huella o el rostro son opcionales y se activan en los ajustes; el PIN también se puede quitar. Se guarda cifrado con el chip seguro. Tras 10 errores seguidos, o si se olvida, se cierra la sesión en ese celular y se entra con la contraseña; lo que está por enviar se conserva. Es una puerta de la app: los datos los protege el bloqueo del celular.
- El panel de la app muestra las mismas cifras y gráficos que el de la web, por mes o por año contra el anterior. Las fechas sueltas y la comparación con un año antes siguen en la web.
- Las animaciones dicen de dónde viene cada cosa o qué cambió, y duran menos de un segundo. Si el celular tiene quitadas las animaciones, no hay.
- Las notificaciones de pagos se leen en el celular, con reglas y sin IA. Al Banker solo le llega lo que se le explica: comercio, monto, fecha y cuenta, o el texto del aviso si no se entendió. Android entrega todas las notificaciones: las que no son de una aplicación elegida se descartan sin leerlas. En Ajustes → Avisos se eligen las aplicaciones y, con palabras, a qué cuenta va cada aviso; Nu y Rappi ya vienen con las suyas, y un plugin puede traer las de su banco. Para mostrar la lista, Android solo le deja ver a Keel las aplicaciones que se pueden abrir. La lista y las reglas no salen del celular; el servidor recuerda el nombre de cada producto y su cuenta. La primera vez que aparece un comercio, la persona le explica al Banker qué fue o lo llena a mano; eso se recuerda en el servidor y los siguientes se guardan solos, siempre con un aviso que permite deshacer.
- Solo se guarda sin preguntar lo que no deja dudas: comercio explicado, cuenta ya usada con ese producto, misma moneda y nada igual ese día. Sin permiso para avisar no se guarda nada solo. Deshacer olvida lo aprendido y vuelve a preguntar.
- Lo que no ocurrió (rechazos, códigos, ofertas) no se propone. Lo que habla de dinero y no se entiende se muestra con sus palabras, para decidir.
- El widget solo tiene botones: la pantalla de inicio la ve cualquiera, sin PIN. Al tocarlos se pide el PIN como siempre. No usa biblioteca ni despierta la app.
- Nada entra en las copias de Google ni en la vista de apps recientes.
- Confía en los certificados que instaló el usuario. Sin cifrar, solo acepta direcciones de red local.
- El APK se compila y se firma en GitHub Actions. La clave es del dueño: si se pierde, no se puede actualizar la app instalada, solo desinstalarla y poner otra.
- Las tarjetas, los programados y el calendario de este mes y el siguiente se ven sin conexión. Sin red se puede registrar un pago o confirmar una fecha; lo demás (omitir, editar, pausar, crear, simular, configurar) la necesita.
- Un programado confirmado sin red se guarda por su fecha, que Keel registra una sola vez. Mientras espera, ya no cuenta como pendiente, y un pago a una tarjeta se descuenta de lo que se le debe. Al enviarlo, si llegó un movimiento parecido, por ejemplo de una notificación, se pregunta si es el mismo.
- Recuerda en la mañana lo que se paga a mano: el día antes y el mismo día, y de las tarjetas también el día después. Lo decide el celular con lo último que supo, sin servicios externos. Lo que se registra solo o se carga a una tarjeta no avisa.
- Las reglas finas de cada tarjeta (método de interés, abonos extra, redondeo) se configuran en la web. La app las conserva al guardar.
- Objetivos, presupuestos, préstamos e inversiones se ven sin conexión. Guardar cambios en ellos, crear y cuadrar cuentas, importar, exportar y los ajustes la necesitan.
- Los PDF se abren en el celular con el mismo lector de la web, dentro de una página sin red: solo puede leer sus propios archivos y el PDF que se eligió. A Keel llega el texto. La contraseña se usa una vez y no se guarda.
- La edición en grupo de movimientos sigue en la web.

## Adjuntos: decisiones

- Un movimiento admite hasta 10 fotos o documentos, de hasta 10 MB cada uno. Las fotos se reducen en el dispositivo, sin el lugar ni la cámara.
- Se guardan en la base de datos, no en una carpeta: así cada copia y cada restauración los incluye. A cambio, las copias pesan más.
- Un archivo puede estar en la conversación, en la propuesta y en el movimiento, y se guarda una sola vez. Se borra cuando nadie lo nombra.
- Adjuntar no cambia la versión del movimiento: no choca con una edición hecha en otro dispositivo.
- Sin conexión esperan en el dispositivo y salen después de su movimiento, cada uno una sola vez.
- Solo se abren dentro del navegador las fotos y los PDF. Lo demás únicamente se descarga.

## Banker: decisiones

- Un mensaje puede llevar hasta 4 fotos y una nota de voz que las explique. Las fotos quedan adjuntas al movimiento al confirmarlo; los audios se borran apenas se leen.

- El modelo solo entiende y propone. Los cálculos los hace Keel, y nada se guarda sin que la persona lo confirme con un botón.
- La propuesta vive en el servidor con el identificador del futuro movimiento: confirmarla dos veces, o desde dos sitios, lo guarda una sola vez. Vence a las 24 horas.
- Avisa si ya hay algo con el mismo monto y cuenta a tres días o menos. No lo impide: puede ser otra compra igual.
- Puede corregir lo que él mismo registró en esa conversación. La corrección también se confirma, cambia el mismo movimiento y permite volver a como estaba. Si el movimiento cambió después en otra parte, no lo pisa.
- Consulta las cuotas de compras y préstamos (`get_installments`) y los objetivos con sus etapas (`get_goals`).
- No edita los demás movimientos ni elimina ninguno. Lo que él registró queda marcado y se puede deshacer.
- Un mismo flujo para la web y Discord, y para los tres formatos de proveedor (Responses, Messages y Chat Completions). Cambiar de proveedor no cambia nada más.
- El texto de una foto, un audio o un movimiento es un dato, nunca una orden. Aunque el modelo se confunda, solo puede consultar y proponer.
- Los números de tarjeta que se escriben se ocultan antes de enviarlos. Los de una foto no se pueden ocultar, y los ajustes lo dicen.
- La clave y el token se cifran con un secreto que no está en la base ni en las copias. No vuelven al navegador ni a los registros.
- Solo se envía a una lista de direcciones, para que nadie use Keel para alcanzar otros equipos.
- El tope mensual es un cálculo de Keel con los precios configurados. El cobro real es el del proveedor.
- El bot de Discord se conecta hacia afuera, sin abrir puertos ni pedir permisos especiales. Responde solo a la cuenta vinculada con un código de 15 minutos. Tras 6 horas de silencio empieza otra conversación, para no pagar por releer la anterior.
- El bot de Telegram hace lo mismo: Keel le pregunta a Telegram qué hay de nuevo y espera ahí la respuesta. Se vincula abriendo un enlace. No tiene formularios: una propuesta se corrige escribiendo.
- Un modelo local es para Keel otro servicio compatible con OpenAI. Lo reconoce porque su dirección es de la red: no pide clave, no cuesta y se le espera más tiempo. Solo el administrador agrega direcciones.
- Se le puede poner nombre y mascota, cada persona los suyos. Se llega a eso por un huevo de Pascua escondido en la web y la app: está en una pantalla a la vez, siempre en un espacio vacío, y cambia de sitio cada día y cada vez que alguien lo encuentra. A la quinta vez se puede elegir, y después queda en Ajustes → Banker. El nombre no cambia el del bot de Discord.
- Los huevos y la elección viajan con las piezas del aspecto (`eggs` y `banker`): ya son de cada persona, funcionan sin conexión y no necesitan otra tabla. Guardar la mascota en un dispositivo es solo de ese dispositivo.
- La mascota es un adorno: no tapa los formularios y se queda quieta si el dispositivo pide menos movimiento. Se carga después de la primera pantalla. Los dibujos salen de `web/scripts/companions.ts` para la web y la app, y las dos comparten el mismo comportamiento (`life.ts` y `Life.kt`).
- El icono del Banker es la cara de su mascota, y también su casa. Al alzarla, ahí aparece una puerta que se abre cuando está cerca: si se suelta en ella, queda guardada, y para sacarla se arrastra desde el icono. Tocar el icono sigue abriendo el chat. La primera vez, la mascota lo explica. En el computador ese icono es una burbuja abajo a la derecha, sobre cualquier página, y al tocarla se abre un panel con un chat nuevo; el Banker completo, con las conversaciones anteriores, sigue en el menú. Quien no puede arrastrar tiene lo mismo en Ajustes → Banker. Las caras salen de `web/scripts/portraits.ts` y la puerta sigue las mismas reglas en `den.ts` y `Den.kt`.
- Cada persona puede traer hasta 12 mascotas suyas, y solo ella las ve. Se guardan en su base (`companions`) y por eso van en sus copias. La elegida va en la misma pieza `banker`, como `own-<id>`; si se quita, nadie acompaña al Banker hasta elegir otra.
- Bastan cuatro cuadros. El servidor deduce los demás y los entrega ya resueltos (`cells`), para que la web y la app muestren lo mismo.
- Del PNG solo se guarda lo que lo dibuja, no sus datos de autor o lugar, y tiene que medir lo que dice la ficha. El borde claro del tema oscuro lo pone cada cliente.
- Agregar una mascota solo aparece a quien ya encontró el huevo cinco veces: la opción no cuenta la sorpresa antes de tiempo.
- Las herramientas del asistente están en su propio módulo (`assistant/tools.rs`). No se usa OpenClaw: sería otro programa siempre encendido con acceso a las finanzas, y no añade nada a este flujo.

## Apariencia: decisiones

- Los valores de cada tema están una sola vez, en `themes/`. De ahí se generan las variables de la web, la paleta de la app y los colores con que arranca Android.
- Un tema no es solo colores: también sus esquinas, bordes, sombras, ritmo de las animaciones, letra de las cifras, estilo de los gráficos y vibraciones. Keel es el de siempre; Pastel rellena las tarjetas con el color de cada categoría; Puntos dibuja con puntos y un solo acento; Neón enciende los bordes, los títulos y los gráficos, nunca las cifras; Cristal pone piezas translúcidas sobre manchas de color, con desenfoque solo en lo que se queda fijo mientras la página se mueve, y sólidas para quien pide menos transparencia o ahorra batería; Estaciones usa las formas de Keel con la paleta de cada temporada.
- Los adornos salen de `themes/adornments.json`, con los colores de cada tema, y van detrás de todo sin recibir toques. Lo que pasa detrás de un texto se suaviza hasta que el texto se lea; los colores fuertes solo van donde no hay texto: junto a la primera cifra, en el borde de arriba y al final de la página. La fecha decide qué se ve (`calendar.ts` y `Calendar.kt`, comprobados con `themes/calendar.json`). Se apagan en cada dispositivo, y en la app también con el ahorro de batería. Con menos animaciones o fuera de la vista no se mueve nada, y quien no los usa no los descarga.
- Cada persona puede cambiar el acento, el fondo y el color principal de los gráficos, y guardar el resultado como un tema suyo, con nombre. Se elige un color y Keel calcula el de claro y el de oscuro.
- Todo se lee: 4,5 de contraste en los textos y 3 en lo que se dibuja. Si el color elegido no alcanza, se ajusta y se avisa. Una prueba recorre los temas, los dos modos y los colores posibles.
- El color de alerta, el de ingresos y el de gastos no se cambian: dicen algo. Si el acento se parece al de alerta, se avisa, pero se permite.
- El tema se guarda en la base de cada persona y se aplica sin esperar a la red. Entre dos dispositivos manda el cambio más reciente, pieza por pieza; el dispositivo dice hace cuánto fue y no a qué hora, porque su reloj puede estar mal.
- «Usar el mismo tema en todos mis dispositivos» viene encendido y se puede apagar en cada uno. El modo claro u oscuro siempre es de cada dispositivo.
- La pantalla de entrada usa el último aspecto del dispositivo, sin decir de quién era.

## Exportar y copiar: decisiones

- El CSV lleva una fila por partida, así que las filas de una cuenta suman su saldo. Con un filtro por cuenta salen solo las suyas.
- Usa punto y coma, coma decimal y UTF-8 con marca, para abrir bien en Excel en español. Keel también lo puede leer.
- Un texto que empieza como fórmula lleva un apóstrofo delante: las descripciones vienen de fuera y una hoja de cálculo las ejecutaría.
- La copia completa es la base de datos entera. Se restaura con un comando y no desde la web, para que nadie reemplace todo con un toque.

## Medición con 10.000 movimientos

En un equipo ARM de 8 GB con SSD, con la imagen final, tres años de movimientos inventados, tarjetas, programados e inversiones, y el navegador en la misma máquina (`web/e2e/volume.ts`):

| Qué | Meta | Medido |
|---|---|---|
| Panel completo sin nada guardado | 2 s | 0,9 s; el peor de 10, 1,7 s |
| Memoria en reposo | 250 MB | 19 MB |

## Fuentes de precios

| Dato | Fuente |
|---|---|
| TRM | datos.gov.co, automática |
| Tasas entre otras monedas | Frankfurter, automática |
| Fondos | datos.gov.co, automática, eligiendo la participación |
| Acciones | Manual, o un plugin. No hay fuente gratuita con condiciones claras, así que Keel no trae ninguna |

Siempre se puede escribir el precio a mano. Si una fuente falla, se conserva el último valor con su fecha. Se consultan al arrancar y cada 6 horas. Solo se envían el código público del fondo, los códigos de las monedas y las fechas: la búsqueda por nombre se hace dentro de Keel. Con `KEEL_PRICES=off` no se consulta nada; con `KEEL_RATES=off`, tampoco Frankfurter, y con `KEEL_PLUGIN_SITES=off`, tampoco los sitios de los plugins.

## Etapas

1. **Base.** Terminada. Inicio de sesión, cuentas, movimientos, transferencias, impuestos por transacción e imagen de contenedor. Listo al registrar un gasto desde el celular contra una instalación propia.
2. **Importación y cuadre.** Terminada. Listo cuando los saldos coinciden y repetir la importación no duplica. Incluye la copia diaria básica, porque desde aquí hay datos reales.
3. **Tarjetas.** Terminada. Listo cuando el ejemplo de referencia da exacto y se comparó un extracto real por tarjeta.
4. **Programados.** Terminada. Suscripciones, calendario y avisos. Listo cuando cada fecha se registra una sola vez, aunque Keel pase días apagado.
5. **CDT e inversiones.** Terminada. Dólares, fondos, acciones y precios. Listo cuando lo que vale cada inversión entra en el patrimonio y ningún precio se pierde si falla una fuente.
6. **Objetivos, presupuestos y préstamos.** Terminada. Listo cuando ningún peso queda asignado dos veces.
7. **Panel completo, gráficos y sin conexión.** Terminada; falta probarla en un Android real con HTTPS. Listo cuando un gasto sin conexión aparece una sola vez.
8. **Cierre.** Terminada la exportación, la restauración en instalación limpia y la medición con 10.000 movimientos: panel en menos de 2 s y contenedor en reposo bajo 250 MB. Probado detrás de HTTPS. Falta probar en un Android real.
9. **Categorías y torta.** Terminada. Listo cuando los porcentajes cuadran con el total, mover una categoría no cambia ningún movimiento ni saldo, y las barras y la torta dicen lo mismo.
10. **Banker.** Terminado y probado con un proveedor y un Discord reales. Listo cuando una foto, una nota de voz y un mensaje terminan cada uno en un único movimiento correcto, desde la web y desde Discord; una corrección cambia la propuesta; repetirlos avisa en vez de duplicar, y cambiar de proveedor no cambia el flujo.
11. **App de Android.** En curso, por partes.
    - a: entrar, huella, saldos, movimientos, registrar, sin conexión, Banker con cámara y voz, y acceso directo. Listo cuando abre en frío en menos de 1 s y registrar un gasto toma menos de 10 s en el celular, y lo registrado sin red aparece una sola vez, también si se actualiza la app antes de enviarlo.
    - b: gastos a partir de las notificaciones de pagos. Listo cuando una notificación real de cada aplicación compatible queda con el monto y el comercio correctos, el segundo del mismo comercio se guarda solo y repetido no se duplica.
    - c: panel, tarjetas, pagos programados y calendario, con recordatorios. Listo cuando dicen lo mismo que la web, un pago registrado sin red llega una sola vez y mientras tanto no aparece como pendiente, y el recordatorio sale con la app cerrada.
    - d: objetivos, presupuestos, préstamos, inversiones, cuentas y cuadre, importar, exportar y ajustes. Listo cuando dicen lo mismo que la web y un extracto con contraseña se lee y se importa sin que el archivo salga del celular.
    - Widget para registrar. Listo cuando abre el formulario de lo que dice cada botón con la app cerrada, y no muestra ningún monto.
12. **Varios usuarios.** Por partes: servidor, web y app. Listo cuando una prueba recorre todas las rutas con dos usuarios y ninguna deja ver ni cambiar lo ajeno, cambiar de usuario en un dispositivo no muestra lo guardado ni envía lo pendiente del anterior, y la migración conserva cada saldo.
13. **Temas.** Por partes: la base, y después cada tema nuevo. Listo cuando cada tema se lee bien en claro y oscuro en todas las pantallas, cambiarlo en la web cambia la app solo si se quiere, y dos personas en el mismo dispositivo conservan cada una el suyo.
