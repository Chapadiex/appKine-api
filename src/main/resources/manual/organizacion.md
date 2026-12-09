---
id: organizacion
titulo: Organización
grupo: Configuración
rutas: ["/organizacion", "/organizacion/suscripcion", "/organizacion/marca", "/organizacion/inteligencia-artificial", "/organizacion/recepcion", "/organizacion/auditoria", "/atencion/politica-de-enmienda"]
permisos: []
relacionadas: [sedes, colaboradores, permisos-por-rol, biblioteca, primeros-pasos, portal-del-paciente]
palabras: [centro, cupo de ia, consumo de ia, cupo mensual, ia integrada, ia con tu key, cuenta de anthropic, claude, anthropic, clave de api, modelo del asistente, datos fiscales, cuit, razón social, marca, logo, colores, inteligencia artificial, consentimiento, suscripción, pago automático, débito automático, plan, cambio de plan, subir de plan, auditoría, enmienda, cobrar antes de atender, cobro previo, cobro obligatorio]
---

## Para qué sirve

Reúne los datos y la configuración de **todo el centro**, no de una sede. En **Configuración →
Organización** tenés pestañas: **Datos del centro**, **Marca**, **Recepción**, **ARCA**, **Permisos por rol**
y **Política de enmienda**. Cada persona ve las pestañas que su permiso le deja usar.

**Suscripción**, **Inteligencia artificial**, **Portal del paciente** y **Auditoría** son entradas
propias del grupo **Configuración** del menú. El portal se explica en su propia ficha; las otras,
acá.

> [!consejo]
> Los datos fiscales que cargás acá los usan todas las sedes que no tienen los suyos. No hace falta
> repetirlos sede por sede.

## Tareas

### Editar los datos fiscales del centro

![La tarjeta Datos fiscales, con el botón Editar marcado](captura:organizacion/datos-fiscales)

1. Entrá a :icono[configuracion]: **Configuración → Organización**. Se abre la pestaña **Datos del centro**.
2. En la tarjeta **Datos fiscales**, tocá **Editar**.
3. Completá **Razón social**, **CUIT o identificación fiscal** y **Domicilio fiscal**. Todos son
   opcionales, y vaciar un dato lo borra.
4. Tocá **Guardar los cambios**.

El nombre del centro y la zona horaria no se cambian desde esta pantalla.

### Cargar los datos de contacto del pie

1. En la pestaña **Datos del centro**, tarjeta **Datos de contacto**, tocá **Editar**.
2. Completá **Teléfono**, **Email**, **Sitio web**, **Dirección** y, si querés, una **Leyenda del
   pie** (por ejemplo, el horario de atención).
3. Tocá **Guardar los cambios**.

Estos datos se ven en el pie de cada pantalla, para todas las personas del centro.

### Cambiar los colores y el logo del centro

![La pestaña Marca, con el tema, una paleta y el botón Guardar los cambios marcados](captura:organizacion/marca)

1. Tocá la pestaña **Marca**.
2. Elegí qué tema vas a editar: **Tema claro** o **Tema oscuro**.
3. Tocá una de las **Paletas**, o una zona de la maqueta de la pantalla (barra lateral, cabecera,
   tarjetas, botones). Ajustá el color con el selector, el código o los botones :icono[menos]: y
   :icono[agregar]: para hacerlo más claro o más oscuro.
4. Tocá **Guardar los cambios**, arriba, en la misma fila que **Tema claro** y **Tema oscuro**. Si
   te arrepentiste, tocá **Descartar**, al lado.

Mientras no guardes, al lado de los botones dice que estás viendo los cambios sólo vos.

Para el logo, tocá **Subir logo** (o **Reemplazar**) en cada tema; **Quitar** lo saca. El logo se
guarda apenas lo subís: PNG, JPG o WebP de hasta 500 kB.

> [!importante]
> Si aparece un **aviso de contraste**, el texto puede no leerse bien con ese color. Tocá **Usar el
> tono sugerido** para corregirlo.

### Aceptar el consentimiento para usar inteligencia artificial

1. Entrá a :icono[configuracion]: **Configuración → Inteligencia artificial**. Se abre la pestaña
   **Funciones**.
2. Leé el texto de **Consentimiento para usar inteligencia artificial**.
3. Tocá **Acepto en nombre del centro**.

Hasta que el centro lo acepta, ninguna función de inteligencia artificial anda, ni siquiera con el
modelo instalado en el servidor. Queda registrado quién lo aceptó y cuándo. Si el texto cambia, hay
que volver a aceptarlo.

### Prender o apagar funciones de inteligencia artificial

![La pestaña Inteligencia artificial, con el interruptor del Asistente de datos y su estado marcados](captura:organizacion/inteligencia-artificial)

1. Entrá a :icono[configuracion]: **Configuración → Inteligencia artificial**. La pantalla tiene
   tres pestañas: **Funciones**, **Modelo del asistente** y **Telegram**.
2. En la pestaña **Funciones**, tocá el interruptor de la función: **Asistente de datos**,
   **Evolución del caso**, **Sugerencias de evolución** o **Biblioteca del centro**.
3. Mirá el estado a la derecha: **Activa** o **Apagada para el centro**.

Al apagar una función, su pantalla desaparece del menú para todo el centro.

### Ver cómo tiene IA el centro y cargar su clave de Anthropic

1. En **Configuración → Inteligencia artificial**, tocá la pestaña **Modelo del asistente**.
2. Mirá **Cómo tiene IA el centro**. Lo define el plan que contrataron, no se elige acá:
   - **IA integrada** (incluida en tu plan): la plataforma presta el servicio con su propia clave de Anthropic. No hay nada
     que cargar ni que pagar aparte a Anthropic.
   - **IA con tu key**: el centro usa su propia clave de Anthropic y lo que use el asistente
     se cobra en la cuenta de Anthropic del centro. Seguí con los pasos de abajo.
   - **Sin IA**: el plan no incluye inteligencia artificial. Para sumarla, pedí el cambio de plan.
3. Solo con **IA con tu key**: creá una clave de API en
   [Claude Console](https://platform.claude.com) (**Settings → API keys**), pegala en **Clave de
   API de Anthropic** y tocá **Verificar y guardar**. AKINE la verifica con Anthropic antes de
   guardarla.

La clave se guarda cifrada y no se vuelve a mostrar: después solo se ven sus últimos cuatro
caracteres, quién la cargó y cuándo. **Probar** la vuelve a verificar y **Borrar la clave** la quita:
sin clave el asistente no responde hasta que cargues otra. Con IA integrada o sin IA no se puede cargar
ni borrar una clave, y el centro no ve nada de la clave de la plataforma.

### Ver cuánto usó la IA este mes y qué pasa al llegar al cupo

1. En **Configuración → Inteligencia artificial**, tocá la pestaña **Modelo del asistente**.
2. Mirá **Consumo del mes**.
   - Con **IA integrada**: el consumo estimado en dólares, qué porcentaje es del **cupo mensual**, las
     consultas hechas, cuántas quedan al costo promedio del mes y la fecha en que el cupo se termina
     si se sigue al ritmo actual.
   - Con **IA con tu key**: solo lo ve quien administra el centro, y es una estimación de lo que
     se cobra en la cuenta de Anthropic del centro. No hay cupo.

El cupo es la plata que AKINE pone cada mes para la IA del centro. Lo fija la plataforma y el centro no
lo pide ni lo cambia. Al llegar al **80 %** del cupo aparece un aviso. Al llegar al **100 %** la IA del
centro se detiene hasta el mes siguiente y el asistente responde «El asistente llegó al cupo de este mes
y no puede responder. Avisale a quien administra el centro.». Si el centro necesita más IA, tiene que
hablar con AKINE: el cupo lo cambia la plataforma.

> [!importante]
> Los montos son una **estimación** con los precios de cada modelo, no lo que factura Anthropic. El mes
> se cuenta en horario UTC: el cupo vuelve a cero a las 21:00 de Argentina del último día del mes.

No hay otro modelo de respaldo: si la clave que corresponde falla (revocada o sin crédito), el
asistente muestra «El asistente no está disponible en este momento. Avisale a quien administra el
centro.» hasta resolverlo.

> [!consejo]
> Con tu key, poné un tope de gasto mensual en Claude Console (**Settings → Limits**).

### Conectar un bot de Telegram

1. En **Configuración → Inteligencia artificial**, tocá la pestaña **Telegram**.
2. Seguí la guía de **Carga por Telegram**: **Crear el bot en Telegram** y después **Conectar el
   bot a AKINE**.

Con el bot conectado, cada profesional vincula su Telegram desde el **Asistente de datos**.

### Ver tu plan y cuánto usaste

1. Entrá a :icono[configuracion]: **Configuración → Suscripción**. Se abre la pestaña **Plan**.
2. Mirá **Tu plan** (estado y fechas), **Uso del plan** (cuánto usás de cada tope, como sedes,
   profesionales y pacientes activos) y **Qué incluye**, que dice si tenés **IA integrada**,
   **IA con tu cuenta de Anthropic** o ninguna.
3. En **Términos y condiciones** ves la versión vigente y cuándo se aceptó.

Los pagos que ya hiciste están en la pestaña **Pagos**, en **Pagos anteriores**.

### Pagar la suscripción con Mercado Pago

1. Entrá a :icono[configuracion]: **Configuración → Suscripción** y tocá la pestaña **Pagos**.
2. En la tarjeta **Pagar por adelantado**, tocá uno de los botones de meses, o escribí **Otra
   cantidad (1 a 12)**.
3. Mirá el desglose: el precio mensual en dólares (US$) de tu plan con sus servicios y de la
   inteligencia artificial si la tenés (integrada o con tu key, cada una con su precio), el descuento por cantidad de meses y el total en dólares,
   con el IVA incluido.
4. Mirá el **Total a pagar**, en pesos: es el total en dólares al tipo de cambio del día, que figura
   debajo con su fecha.
5. Tocá **Pagar con Mercado Pago**. Se abre Mercado Pago en otra pantalla.
6. Pagá en pesos, en una sola cuota, con tarjeta, dinero en cuenta o efectivo, y volvé a AKINE con
   el botón de Mercado Pago.

Al volver, la pantalla muestra cómo quedó el pago:

- **Aprobado**: el pago se acreditó y la suscripción ya figura pagada hasta la nueva fecha.
- **Pendiente de acreditación**: por ejemplo, un pago en efectivo que todavía no llegó. Cuando
  Mercado Pago lo acredite, se registra solo; no hace falta que vuelvas a pagar.
- **Rechazado**: Mercado Pago no aceptó el pago. Tocá **Reintentar** y probá con otro medio.

> [!consejo]
> Si pagás durante la prueba gratis, no perdés los días que te quedan: la suscripción se suma a
> continuación.

> [!importante]
> El monto en pesos queda fijo al tocar **Pagar con Mercado Pago**: si el tipo de cambio cambia
> mientras pagás, se cobra lo que viste.

> [!importante]
> Si el centro quedó **sin acceso** por falta de pago, quien administra el centro igual puede
> entrar, y solo ve la pantalla de **Suscripción** para pagar. El resto del sistema se habilita
> cuando el pago se acredita.

### Activar el pago automático

Con el pago automático, Mercado Pago cobra la suscripción todos los meses y no hace falta entrar a
pagar.

1. Entrá a :icono[configuracion]: **Configuración → Suscripción** y tocá la pestaña **Pagos**.
2. En la tarjeta **Pago automático mensual**, mirá el monto estimado por mes.
3. Escribí el **correo de tu cuenta de Mercado Pago**. Tiene que ser el de la cuenta con la que vas
   a pagar.
4. Tocá **Activar pago automático**. Se abre Mercado Pago en otra pantalla.
5. Autorizá el pago automático en Mercado Pago y volvé a AKINE con el botón de Mercado Pago.

El primer cobro llega cuando vence lo que ya tenés pagado, o la prueba gratis. Si ya venció, se
cobra en el momento. Cada cobro extiende la suscripción un mes.

> [!importante]
> El monto en pesos se ajusta solo con el tipo de cambio y los precios vigentes. Mercado Pago te
> avisa cuando cambia, y la tarjeta muestra el monto nuevo.

> [!consejo]
> Con el pago automático activo no hace falta pagar por período, y AKINE no manda los avisos de
> «tu suscripción vence». Si querés pagar varios meses juntos con descuento, primero cancelá el
> pago automático.

### Cancelar el pago automático

1. Entrá a :icono[configuracion]: **Configuración → Suscripción** y tocá la pestaña **Pagos**.
2. En la tarjeta **Pago automático mensual**, tocá **Cancelar pago automático** y confirmá con
   **Sí, cancelar**.

Mercado Pago deja de cobrar. Lo ya pagado se mantiene hasta su fecha.

### Pedir un cambio de plan

1. Entrá a :icono[configuracion]: **Configuración → Suscripción** y tocá la pestaña **Cambio de plan**.
2. En la tarjeta **Cambio de plan**, tocá **Pedir un cambio de plan**.
3. Elegí el **Plan**, marcá los servicios que querés tener (**Kinesiología y rehabilitación**,
   **Actividades y clases**) y qué **Inteligencia artificial** querés: **IA integrada** (incluida en tu plan: AKINE pone el
   servicio, con un cupo mensual de consumo), **IA con tu key** (cargás tu propia clave de Anthropic
   y pagás tu consumo a Anthropic) o **Sin IA**. Cada nivel tiene su precio y elegís uno solo.
4. Revisá **Lo que pedís**. Si querés, dejá un **Comentario**.
5. Tocá **Enviar el pedido**.

La administración de AKINE lo revisa. Mientras espera, la tarjeta dice **Esperando respuesta** y
podés tocar **Cancelar el pedido**. Si lo aprueba, el cambio se aplica solo; si lo rechaza, ves el
motivo.

> [!importante]
> Si bajás a un plan con menos sedes, profesionales o pacientes activos de los que tenés, el panel
> te avisa cuántos sobran. Podés enviar el pedido, pero no se aprueba hasta que cierres sedes, des
> de baja profesionales o desactives perfiles de paciente. Si dejás un servicio, por ejemplo Actividades, sus pantallas quedan en **solo
> lectura**: podés consultar todo, pero no cargar ni cambiar nada.

### Decidir si se cobra antes de atender

1. Entrá a :icono[configuracion]: **Configuración → Organización** y tocá la pestaña
   **Recepción**.
2. En **¿Cobrás antes de atender?**, elegí **No**, **Avisar** u **Obligatorio**.
3. Tocá **Guardar**.

Vale para todas las sedes y todos los servicios del centro. Con **No**, la recepción no exige el
cobro, pero igual muestra el coseguro o el precio particular apenas llega el paciente y ofrece
**Cobrar**. Con **Avisar**, la recepción muestra lo que falta cobrar y deja seguir. Con
**Obligatorio**, sin el cobro no se pasa a la sala de espera; quien administra la sede puede
autorizar una excepción con motivo.

### Decidir qué puede hacer cada rol

1. Entrá a :icono[configuracion]: **Configuración → Organización** y tocá la pestaña **Permisos
   por rol**.
2. Elegí **Secretaría** o **Profesional**, marcá los permisos de cada pantalla y tocá **Guardar**.

El paso a paso completo está en la ficha **Permisos por rol**.

### Consultar la auditoría

1. Entrá a :icono[configuracion]: **Configuración → Auditoría**.
2. Arriba, en la cabecera, elegí un solo criterio: **Historial de una entidad**, **Actividad de
   una persona** o **Ventana temporal**.
3. Completá los datos que pide ese criterio.
4. Tocá **Buscar**.

La auditoría muestra quién hizo qué, sobre qué, cuándo y con qué motivo. Al entrar no muestra
nada hasta que buscás.

### Fijar cuántos días se puede enmendar una sesión

1. Tocá la pestaña **Política de enmienda**.
2. En **Días para enmendar**, escribí un número de 1 a 3650.
3. Mirá **Así se aplica** para ver cómo queda.
4. Tocá **Guardar la ventana**.

Una enmienda es una corrección de una sesión ya cerrada, siempre con motivo. Pasada la ventana, la
atención queda como se registró.

> [!importante]
> Achicar la ventana alcanza también a las sesiones ya cerradas: las que queden afuera dejan de
> poder enmendarse desde hoy.

## Qué significa cada estado

- **Activa** (estado operativo del centro): el centro opera con normalidad.
- **Suspendida**: el centro queda en solo lectura hasta que se reactive. Nada se borra.
- **Cancelada** o **Dada de baja**: el centro ya no opera. Solo se puede consultar.
- **En prueba** (suscripción): el centro está en la prueba gratis y opera normalmente.
- **Pagado hasta** (suscripción): hasta qué día está cubierto el centro. Cada pago lo extiende.
- **Prueba vencida**: terminó la prueba. Se puede consultar y exportar, pero no cargar nada nuevo
  hasta elegir un plan.
- **Apagada para el centro** (función de IA): el centro la apagó; su pantalla no se ve.
- **No disponible en el servidor**: la instalación no ofrece esa función. No se prende desde acá.
- **Necesita …**: la función depende de otra que está apagada. Por ejemplo, las sugerencias
  necesitan Evolución y Biblioteca.

## Problemas comunes

- **No anda ninguna función de inteligencia artificial**: el centro todavía no aceptó el
  consentimiento. Lo acepta quien administra el centro, en la pestaña **Inteligencia artificial**.
- **No veo las pestañas Marca, Recepción ni Permisos por rol, ni la entrada Inteligencia
  artificial**: hacen falta permisos para editar la organización. Pedíselo a quien administra el
  centro. Para la pestaña **Política de enmienda** hace falta el permiso para
  administrar sedes, y para la entrada **Auditoría**, el permiso para ver la auditoría.
- **«El CUIT no es válido: revisá el dígito verificador.»**: revisá el número. AKINE controla el
  último dígito.
- **Dice «El pago en línea no está disponible; comunicate con AKINE»**: la plataforma todavía no
  cargó los precios o el tipo de cambio, o el pago con Mercado Pago no está activado en esta
  instalación. Pedí el pago a la administración de AKINE, que lo registra a mano.
- **«No se pudo cobrar el pago automático»**: Mercado Pago no pudo cobrar este mes. Revisá el
  medio de pago en tu cuenta de Mercado Pago: lo vuelve a intentar. Si la suscripción vence sin
  pago, siguen los plazos de siempre: 3 días de gracia y después solo lectura.
- **No aparece el botón para pagar por período**: tenés el pago automático activo. Para pagar
  varios meses juntos, cancelá primero el pago automático.
- **Pagué y no figura**: si el pago quedó **Pendiente de acreditación**, esperá a que Mercado Pago
  lo acredite. Si pasó más tiempo del esperado, la administración de AKINE lo ve en su bandeja de
  pagos y lo revisa.
- **«La política cambió mientras la editabas»**: otra persona la guardó antes. Volvé a cargar la
  pantalla y repetí el cambio.
- **«Eso es un token de una suscripción de Claude»**: pegaste el token de `claude setup-token`. El
  asistente necesita una clave de API, que se crea en Claude Console → **API keys**.
- **«Anthropic no reconoce la clave»**: la clave está mal copiada o fue revocada. Creá una nueva en
  Claude Console y volvé a cargarla.
- **«No se pudo verificar la clave»**: AKINE no pudo hablar con Anthropic. No se guardó nada:
  volvé a intentar en un momento.
- **La clave dice «Hay que volver a cargarla»**: cambió la clave de cifrado de la instalación y la
  guardada ya no se puede leer. Mientras tanto el asistente no responde: cargala de nuevo.
- **«El asistente no está disponible en este momento»**: el centro no tiene IA, falta la clave que le
  corresponde o la clave falló (revocada o sin crédito). Con tu key, revisá la clave en
  **Modelo del asistente** y probala; con IA integrada, avisale a quien administra la plataforma.
- **«El nivel de IA del centro no permite cargar una clave»**: el plan es de IA integrada o sin IA.
  Solo el plan de IA con tu key lleva clave del centro.
- **«El motor no responde»**: el programa que corre los modelos no está levantado. Las funciones
  prendidas van a dar error hasta que vuelva. Avisale a quien administra la instalación.
- **Cambié los colores y nadie más los ve**: todavía no guardaste. Mientras no toques **Guardar los
  cambios**, los cambios los ves solo vos.
