# AKINE — Integración con ARCA (factura electrónica), fase 1: configuración

> 07/12/2026. Pedido del usuario: "que quien carga la organización pueda cargar los datos para que
> luego, cuando hagan las facturas de la organización", se autoricen en ARCA. Y después: "que pueda
> funcionar simulando, no voy a hacer lo de homologación". No hay RF en el integrado: el respaldo es
> este pedido explícito.

## 1. Qué es y por qué

ARCA (ex AFIP) autoriza los comprobantes electrónicos por web services SOAP:

- **WSAA** (`LoginCms`): con el certificado del contribuyente se firma un pedido de acceso (TRA, en CMS)
  y vuelve un ticket (token + sign) que vale 12 h. Pedir otro mientras el anterior vale da error
  ("El CEE ya posee un TA valido"): **el ticket se guarda**, no se pide en cada llamada.
- **WSFEv1**: `FEDummy` (estado del servicio), `FECompUltimoAutorizado` (último número de un punto de
  venta y tipo) y `FECAESolicitar` (autoriza y devuelve el CAE).

La fase 1 deja **cargada y probada** la configuración de cada organización. La emisión (fase 2) la lee
por `organization.spi`.

## 2. Objetivos, no objetivos y antiobjetivos

- **Objetivos:** cargar CUIT emisor, condición frente al IVA, punto de venta y ambiente; obtener el
  certificado sin openssl; probar la conexión; que todo funcione **simulado** sin ARCA.
- **No objetivos (fase 2):** emitir facturas, notas de crédito, PDF con QR, configuración por sede con
  CUIT propio, padrón A5.
- **Antiobjetivos:** que la clave privada salga del backend o se devuelva en una respuesta; que una
  falla de ARCA bloquee algo del circuito clínico o del cobro.

## 3. Enfoques considerados

| Enfoque | Qué cambia | Por qué no / sí |
|---|---|---|
| A. Módulo nuevo `invoicing` con su config | Módulo, ArchUnit, spi nuevos | Más limpio para la fase 2, pero la config es un dato de la organización y sumar un módulo para cuatro campos es estructura sin uso todavía |
| **B. Config en `organization`, emisión después por spi** | Una tabla y un servicio en `organization` | **Elegido.** Sigue el molde de Recepción, Marca e IA; la fase 2 consume `ArcaDelCentro` desde `billing` |
| C. Guardar sólo los datos y que el centro use un facturador externo | Nada de SOAP | No cumple "las facturas se autorizan con esos datos" |

SOAP a mano (plantillas XML + `HttpClient` del JDK) en vez de JAX-WS: dos servicios, cuatro operaciones,
sin generar clases de un WSDL. Firma CMS y CSR con BouncyCastle (`bcpkix`), que ya está en el proyecto
por Argon2 (`bcprov`).

## 4. Diseño

### 4.1 Ambientes

| Ambiente | Qué hace |
|---|---|
| `SIMULADO` (por defecto) | `ArcaSimulada`: no sale a la red. Ticket ficticio, `FEDummy` OK, último número desde la base. No exige certificado |
| `HOMOLOGACION` | Adaptador SOAP contra `wsaahomo` / `wswhomo` |
| `PRODUCCION` | Adaptador SOAP contra `wsaa` / `servicios1` |

Las URL son configurables (`akine.arca.*`). El adaptador real queda escrito y **sin probar contra
ARCA**, por decisión del usuario.

### 4.2 Datos (`organization_arca`, V84)

Una fila por organización, nace en la primera edición. Columnas: `cuit`, `condicion_iva`
(`MONOTRIBUTO`, `RESPONSABLE_INSCRIPTO`, `EXENTO`), `punto_venta` (1–99998), `ambiente`,
`certificado_pem`, `clave_privada_cifrada`, `certificado_vence`, `certificado_sujeto`,
`ticket_cifrado` + `ticket_vence` (el TA de WSAA), `ultima_prueba_en`, `ultima_prueba_ok`,
`ultima_prueba_detalle`, `version`.

Cifrado: AES-256-GCM con la clave del despliegue (`akine.arca.clave-cifrado`, vacía → deriva de
`AKINE_JWT_SECRET`), el mismo esquema que los tokens de Telegram.

Tipo de comprobante de la prueba: C (11) para monotributo y exento, B (6) para responsable inscripto.

### 4.3 Certificado

1. **Generar en AKINE (recomendado):** `POST .../arca/solicitud-certificado` crea un par RSA 2048,
   guarda la clave cifrada y devuelve el CSR (sujeto `C=AR, O=<razón social>, CN=akine<orgId>,
   serialNumber=CUIT <cuit>`). El centro lo sube a ARCA ("Administración de certificados digitales") y
   carga el `.crt`.
2. **Traer uno propio:** `PUT .../arca/certificado` con certificado y clave.

Al cargar el certificado: tiene que parsear, no estar vencido y su clave pública tiene que coincidir con
la privada guardada (o la enviada). Si no, 400 `validation-error` con el campo marcado (sin problem type nuevo). Una prueba que falla no es un error HTTP: responde 200 con el resultado.

### 4.4 Estado que ve la pantalla

`SIN_CONFIGURAR` (sin fila o sin CUIT/punto de venta) → `ESPERANDO_CERTIFICADO` (real, con CSR y sin
.crt) → `LISTA` (simulado con datos, o real con certificado vigente) → `CERTIFICADO_VENCIDO`.

### 4.5 Operaciones

Para el centro (`/api/v1/organizations/{orgId}/arca`, `tenant:update`, sólo ORG_ADMIN) y para la
plataforma (`/api/v1/platform/organizations/{orgId}/arca`, `PLATFORM_ADMIN`), las mismas cinco:

| Operación | Qué hace |
|---|---|
| `GET` | Configuración y estado. Nunca la clave ni el ticket |
| `PUT` | CUIT, condición IVA, punto de venta, ambiente, con `version` (409 `concurrent-modification`) |
| `POST /solicitud-certificado` | Genera clave + CSR; borra el certificado anterior |
| `PUT /certificado` | Carga el `.crt` (y opcionalmente la clave) |
| `POST /prueba` | WSAA + `FEDummy` + `FECompUltimoAutorizado`; guarda y devuelve el resultado |

Cambiar CUIT o ambiente invalida el ticket guardado. Todo cambio se audita
(`ORGANIZATION_ARCA_UPDATED`, `..._CERTIFICADO`, `..._PRUEBA`), sin secretos en la auditoría.

### 4.6 Lo que la fase 2 hereda

- `organization.spi.ArcaDelCentro`: configuración lista + `autorizar(comprobante)`.
- Numeración: lock por (organización, punto de venta, tipo) y `FECompUltimoAutorizado` antes de emitir.
- Simulado: CAE de 14 dígitos con vencimiento a 10 días, numeración en la base.
- Una sede con datos fiscales propios (`consultorio.datos_fiscales_propios`) va a necesitar su propia
  configuración: se agrega `consultorio_id` a la tabla.

## 5. Lo que queda al implementador

Nombres de clases, textos de error y la forma exacta del sujeto del CSR. Lo que no se hace en la fase 1:
reintentos con outbox (no hay nada que reintentar sin emisión).

## 6. Design challenge

1. **Ownership:** `organization_arca` es de `organization`; nadie más la toca. La fase 2 la lee por spi.
2. **Ciclos:** ninguna arista nueva entre módulos en la fase 1.
3. **Tenant:** una fila por `organization_id` (unique), FK a `organization`.
4. **Reglas maestras:** no toca HC/Caso/Sesión ni Obligación/Cobro/Caja; la factura será otra cosa más.
5. **Baja lógica:** no hay borrado; regenerar el certificado reemplaza la clave (es un secreto, no
   historia) y queda auditado.
6. **Contrato:** aditivo, 0.226.0 (nació 0.223.0; se renumeró al entrar #277, #280 y #281).
7. **Ruta crítica:** la config no depende de nada; la emisión necesita cobro y liquidación, que existen.
8. **El caso que rompe:** dos pruebas a la vez en real piden dos tickets y ARCA rechaza el segundo
   ("ya posee un TA válido"). Se resuelve tomando la fila `FOR UPDATE` al pedir el ticket y
   reusándolo si sigue vigente. Si el ticket se perdió (base restaurada), el error de ARCA se muestra
   tal cual y vuelve a funcionar al vencer (≤ 12 h).
