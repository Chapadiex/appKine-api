---
id: arca
titulo: Facturación con ARCA
grupo: Configuración
rutas: ["/organizacion/arca"]
permisos: [tenant:update]
relacionadas: [organizacion, cuenta-corriente]
palabras: [arca, afip, factura electrónica, facturación, cuit, punto de venta, certificado, monotributo, responsable inscripto, cae, homologación]
---

## Para qué sirve

Acá cargás los datos con los que tu centro autoriza sus facturas en **ARCA** (la ex AFIP): el
**CUIT**, la **condición frente al IVA**, el **punto de venta** y el **certificado digital**. Se
cargan una sola vez y después cada factura del centro sale con esos datos.

Por defecto el centro trabaja en modo **Simulado**: AKINE responde como si fuera ARCA, sin
conectarse a nada y sin certificado. Sirve para usar y probar la aplicación. Las facturas simuladas
no tienen validez fiscal.

## Tareas

### Cargar los datos del centro

1. Entrá a **Configuración → Organización** y tocá la pestaña **ARCA**.
2. Completá el **CUIT** del centro. Si ya está en los datos fiscales de la organización, aparece
   cargado.
3. Elegí la **condición frente al IVA**: monotributo o exento facturan **C**; responsable inscripto
   factura **B** al paciente.
4. Escribí el **punto de venta**. Tiene que ser uno de tipo *web services* dado de alta en ARCA.
5. Elegí el **ambiente**: **Simulado** para usar AKINE sin ARCA, **Homologación** para probar con
   ARCA de prueba o **Producción** para facturar de verdad.
6. Tocá **Guardar**.

### Obtener el certificado (homologación o producción)

1. Con el CUIT guardado, tocá **Generar pedido de certificado**. AKINE crea la clave y te da el
   pedido para descargar.
2. En el sitio de ARCA, con tu clave fiscal, entrá a **Administración de certificados digitales**,
   creá un alias y subí el pedido. ARCA te devuelve un certificado.
3. En ARCA, en **Administrador de relaciones de clave fiscal**, autorizá ese certificado para el
   servicio **Facturación electrónica (wsfe)**.
4. Volvé a AKINE, tocá **Cargar certificado** y pegá o subí el archivo que te dio ARCA.

Si ya tenés un certificado y su clave hechos por tu cuenta, cargá los dos juntos en **Cargar
certificado**.

### Elegir cómo se facturan los cobros

1. En la pestaña **ARCA**, marcá o desmarcá **Facturar los cobros automáticamente**.
2. Tocá **Guardar**.

Marcado, cada cobro al paciente sale facturado apenas se registra. Desmarcado (lo de fábrica), se
factura a demanda con **Facturar**, en **Ver el comprobante** del cobro (**Pagos y saldos**). Las liquidaciones a
las obras sociales no se facturan desde acá.

### Probar la conexión

1. Tocá **Probar conexión**.
2. AKINE muestra si salió bien y cuál es el último número de factura autorizado en tu punto de
   venta. En Simulado siempre sale bien.

## Qué significa cada marca

- **Sin configurar**: falta el CUIT, la condición frente al IVA o el punto de venta.
- **Esperando certificado**: el ambiente es real y todavía no cargaste el certificado de ARCA.
- **Lista**: el centro puede facturar con estos datos.
- **Certificado vencido**: hay que generar un pedido nuevo y cargar el certificado que dé ARCA.
- **Simulado**: no se conecta con ARCA; las facturas no tienen validez fiscal.

## Problemas

- **"El certificado no corresponde a la clave privada"**: subiste un certificado de otro pedido.
  Usá el que ARCA emitió para el último pedido que generaste en AKINE, o generá uno nuevo.
- **"El certificado es del CUIT … y el configurado es …"**: el certificado es de otro contribuyente.
  Revisá el CUIT guardado.
- **La prueba falla en "Acceso"**: el certificado no está autorizado para **wsfe** en ARCA, o es
  del otro ambiente (homologación y producción usan certificados distintos).
- **La prueba falla en "Consulta"**: el punto de venta no existe o no es de tipo web services.
- **"La configuración cambió mientras la mirabas"**: otra persona guardó antes que vos. Revisá lo
  que quedó y volvé a guardar.
