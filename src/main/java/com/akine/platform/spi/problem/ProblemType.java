package com.akine.platform.spi.problem;

import java.net.URI;
import java.util.Arrays;
import java.util.List;

/**
 * Catalogo unico de los {@code type} de Problem Details que emite la API (RFC 7807, ADR-0005).
 *
 * <h2>Por que existe</h2>
 *
 * <p>El {@code type} es el <b>unico</b> campo de un Problem Detail pensado para que lo lea una
 * maquina: el {@code status} agrupa demasiado —los cuatro conflictos de colaborador y los seis
 * de sede son todos 409— y el {@code detail} es prosa para humanos, que cambia sin previo aviso
 * y esta en castellano. Antes de este enum los valores vivian sueltos como literales en cinco
 * archivos distintos y el frontend mantenia una copia a mano deducida de las descripciones del
 * contrato. Dos listas escritas por separado divergen; la pregunta es solo cuando.
 *
 * <h2>Que garantiza</h2>
 *
 * <ul>
 *   <li><b>Una sola definicion en el backend.</b> Ningun handler declara la URI a mano: todos
 *       la piden aca, asi que un {@code type} nuevo entra por el enum o no entra.</li>
 *   <li><b>Publicacion en el contrato.</b> {@code OpenApiConfig} publica {@link #valores()} como
 *       el schema {@code ProblemType}, un enum de strings. El cliente generado obtiene un tipo
 *       cerrado y comparar contra un valor que no existe deja de compilar.</li>
 * </ul>
 *
 * <p><b>No se toca el schema {@code ProblemDetail}</b>, que es el estandar de Spring y no es
 * nuestro para redefinir. El catalogo se publica al lado, como schema propio.
 *
 * <p>Vive en {@code platform.spi} porque los tres advices que lo usan —{@code platform},
 * {@code organization} e {@code identity}— pertenecen a modulos distintos, y {@code platform} es
 * el unico que los tres pueden alcanzar sin cerrar un ciclo.
 *
 * <p><b>Los nombres nunca se reciclan.</b> Un {@code type} publicado es contrato: cambiarle el
 * significado a uno existente rompe al cliente en silencio, mientras que agregar uno nuevo es
 * aditivo. Sacar uno es incompatible y exige version mayor.
 */
public enum ProblemType {

	// --- Transversales -----------------------------------------------------------------
	/** Cuerpo o parametros invalidos (400). */
	VALIDATION_ERROR("validation-error"),
	/** Sin sesion valida. Solo lo emiten los endpoints de autenticacion (401). */
	UNAUTHORIZED("unauthorized"),
	/** Autenticado pero sin permiso, o sin contexto de trabajo activo (403). Nunca 401. */
	FORBIDDEN("forbidden"),
	/** Recurso inexistente, o de otro tenant (404). Los dos casos son indistinguibles. */
	NOT_FOUND("not-found"),
	/**
	 * Conflicto de NEGOCIO sin un tipo mas especifico (409): recargar no lo resuelve. Nunca una
	 * version vieja, que es {@link #CONCURRENT_MODIFICATION} (DP-21).
	 */
	CONFLICT("conflict"),
	/** Demasiados intentos en la ventana (429). */
	RATE_LIMITED("rate-limited"),
	/** Fallo no previsto. Nunca lleva detalle interno (500). */
	INTERNAL_ERROR("internal-error"),
	/**
	 * La base u otra dependencia de infraestructura no respondio (503). Transitorio: reintentar mas
	 * tarde puede funcionar, y la sesion del usuario sigue valida. Existe para que una caida de la
	 * base durante la autenticacion no se lea como 401 y desloguee a todos (docs/carga.md §6.3).
	 */
	SERVICE_UNAVAILABLE("service-unavailable"),

	// --- Sesion, contexto y proteccion de la sesion --------------------------------------
	/** Credenciales rechazadas. Uniforme exista o no la cuenta (ADR-0018). */
	INVALID_CREDENTIALS("invalid-credentials"),
	/** Refresh ausente, vencido, rotado o reusado. Un solo texto para los cuatro. */
	INVALID_REFRESH("invalid-refresh"),
	/** Token de activacion o de recuperacion invalido, vencido o ya usado. */
	INVALID_TOKEN("invalid-token"),
	/**
	 * La cuenta no acepto la version vigente de los terminos y condiciones (403, 19/11/2026).
	 *
	 * <p>Lo emite cualquier endpoint autenticado salvo los de sesion y los de los propios
	 * terminos, hasta que la cuenta acepte con {@code POST /api/v1/me/terminos}. La sesion sigue
	 * valida: 403 y nunca 401, que el frontend lee como sesion perdida. Lleva la extension
	 * {@code versionVigente}.
	 */
	TERMINOS_PENDIENTES("terminos-pendientes"),
	/** Falta el contexto de trabajo, o el elegido dejo de ser valido (403). */
	MISSING_TENANT_CONTEXT("missing-tenant-context"),
	/** Origin ausente o fuera de la lista blanca en un endpoint que se autentica por cookie. */
	CSRF_REJECTED("csrf-rejected"),

	// --- Organizacion, plan y suscripcion ------------------------------------------------
	/** El slug de organizacion ya esta tomado. */
	ORGANIZATION_SLUG_TAKEN("organization-slug-taken"),
	/** La transicion de suscripcion pedida no existe en la maquina de estados. */
	INVALID_SUBSCRIPTION_TRANSITION("invalid-subscription-transition"),
	/** Se alcanzo un limite del plan contratado. */
	PLAN_LIMIT_EXCEEDED("plan-limit-exceeded"),
	/** El plan contratado no incluye la funcionalidad pedida. */
	FEATURE_NOT_AVAILABLE("feature-not-available"),
	/** Falta el precio vigente de algo contratado: no se puede cotizar ni cobrar (409, 27/11/2026). */
	PRECIO_NO_DEFINIDO("precio-no-definido"),
	/** La suscripcion esta SUSPENDIDA o CANCELADA por la plataforma: no se crea un pago en linea (409). */
	PAGO_NO_ADMITIDO("pago-no-admitido"),
	/** Mercado Pago no respondio al crear o consultar un pago (502, 27/11/2026). */
	PAGO_NO_DISPONIBLE("pago-no-disponible"),
	/** El centro ya tiene un debito automatico vivo: no se activa otro (409, 01/12/2026). */
	DEBITO_AUTOMATICO_YA_ACTIVO("debito-automatico-ya-activo"),
	/** Con el debito automatico autorizado no se paga por periodo: primero se cancela (409, 01/12/2026). */
	DEBITO_AUTOMATICO_ACTIVO("debito-automatico-activo"),
	/** Hay un pago por periodo sin terminar: activar el debito podria cobrar dos veces el mismo mes (409). */
	PAGO_EN_CURSO("pago-en-curso"),
	/** El centro ya tiene un pedido de cambio de plan esperando respuesta (409, 25/11/2026). */
	PEDIDO_DE_PLAN_PENDIENTE("pedido-de-plan-pendiente"),
	/** El pedido de cambio de plan es igual a lo contratado (400). */
	PEDIDO_SIN_CAMBIOS("pedido-sin-cambios"),
	/** El centro supera sedes o profesionales del plan pedido: se ajusta antes de aprobar (409). */
	PEDIDO_EXCEDE_LIMITES("pedido-excede-limites"),
	/** La suscripcion no esta ACTIVA y la operacion la exige. */
	SUBSCRIPTION_SUSPENDED("subscription-suspended"),
	/** La misma clave de idempotencia se reuso con un cuerpo distinto. */
	IDEMPOTENCY_KEY_CONFLICT("idempotency-key-conflict"),
	/**
	 * Otra persona modifico el registro mientras el cliente trabajaba: recargar y reintentar
	 * (409). Es el unico {@code type} de concurrencia optimista en todos los modulos (DP-21): version
	 * comparada a mano, {@code @Version} de JPA y force-increment. Lo emite
	 * {@code GlobalExceptionHandler}.
	 */
	CONCURRENT_MODIFICATION("concurrent-modification"),

	// --- Colaboradores --------------------------------------------------------------------
	/** Esa cuenta ya tiene un vinculo activo con la organizacion. */
	MEMBERSHIP_ALREADY_EXISTS("membership-already-exists"),
	/** El vinculo no esta ACTIVA y la operacion lo exige. */
	MEMBERSHIP_NOT_ACTIVE("membership-not-active"),
	/** La operacion dejaria a la organizacion sin ningun administrador. */
	LAST_ADMIN_REQUIRED("last-admin-required"),
	/** Nadie se revoca a si mismo su ultimo rol administrativo. */
	SELF_REVOKE_NOT_ALLOWED("self-revoke-not-allowed"),
	/** Ese permiso adicional ya esta vigente sobre el vinculo. */
	GRANT_ALREADY_ACTIVE("grant-already-active"),
	/**
	 * La matriz no admite otorgar ese permiso como grant al rol del vinculo (400). Lleva
	 * {@code roleCode} y {@code permissionCode} en propiedades. Antes de 0.84.0 salia como
	 * {@link #VALIDATION_ERROR}.
	 */
	PERMISO_NO_OTORGABLE_AL_ROL("permiso-no-otorgable-al-rol"),

	// --- Sedes --------------------------------------------------------------------------
	/** Ya hay una sede activa con ese nombre en la organizacion. */
	CONSULTORIO_NAME_TAKEN("consultorio-name-taken"),
	/** La sede esta dada de baja y la operacion exige una activa. */
	CONSULTORIO_INACTIVE("consultorio-inactive"),
	/** La sede ya estaba dada de baja. */
	CONSULTORIO_ALREADY_INACTIVE("consultorio-already-inactive"),
	/** La baja dejaria a la organizacion sin ninguna sede activa. */
	LAST_CONSULTORIO_REQUIRED("last-consultorio-required"),
	/** La sede tiene referencias vigentes que impiden darla de baja. */
	CONSULTORIO_HAS_ACTIVE_REFERENCES("consultorio-has-active-references"),
	/**
	 * La sede existe y esta activa pero todavia no esta habilitada para agenda (409, V140). Reservar
	 * un turno, crear una serie o trasladar un turno hacia ella se rechaza hasta que
	 * {@code agendaHabilitada} pase a {@code true}.
	 */
	CONSULTORIO_SIN_AGENDA("consultorio-sin-agenda"),
	/**
	 * El geocodificador de direcciones no respondio o esta apagado en este despliegue (503, con
	 * {@code Retry-After}). La sede se puede guardar igual con la direccion escrita y sin
	 * coordenadas, o fijando la ubicacion a mano.
	 */
	GEOCODIFICADOR_NO_DISPONIBLE("geocodificador-no-disponible"),
	/**
	 * La fuente del tipo de cambio (dolar oficial del Banco Nacion, via dolarapi.com) no respondio o
	 * la consulta esta apagada en este despliegue (503, con {@code Retry-After}). El tipo de cambio
	 * se puede cargar a mano.
	 */
	TIPO_DE_CAMBIO_NO_DISPONIBLE("tipo-de-cambio-no-disponible"),

	// --- Espacios (M04) -------------------------------------------------------------------
	/** Ya hay un espacio vigente con ese nombre en esa sede. */
	ESPACIO_NAME_TAKEN("espacio-name-taken"),
	/** El espacio esta dado de baja y la operacion exige uno activo. */
	ESPACIO_INACTIVE("espacio-inactive"),
	/** El espacio ya estaba dado de baja. */
	ESPACIO_ALREADY_INACTIVE("espacio-already-inactive"),
	/**
	 * La capacidad pedida es menor que la ocupacion ya comprometida.
	 *
	 * <p><b>Reservado en F2.</b> No lo emite nadie mientras no exista ningun modulo que reserve
	 * lugares; se publica desde ya para que su aparicion en F5 no sea un cambio de
	 * comportamiento sorpresivo para el cliente. Lleva {@code requestedCapacity} y
	 * {@code currentOccupancy} como propiedades extra.
	 */
	ESPACIO_CAPACITY_BELOW_OCCUPANCY("espacio-capacity-below-occupancy"),
	/** El espacio tiene ocupacion vigente que impide darlo de baja. <b>Reservado en F2</b>. */
	ESPACIO_HAS_ACTIVE_REFERENCES("espacio-has-active-references"),

	// --- Catalogo clinico: especialidades, practicas y nomencladores (M06) -----------------
	CATALOGO_CODE_TAKEN("catalogo-code-taken"),
	CATALOGO_NAME_TAKEN("catalogo-name-taken"),
	CATALOGO_INACTIVE("catalogo-inactive"),
	CATALOGO_ALREADY_INACTIVE("catalogo-already-inactive"),
	CATALOGO_REFERENCE_INACTIVE("catalogo-reference-inactive"),
	CATALOGO_HAS_ACTIVE_REFERENCES("catalogo-has-active-references"),
	CATALOGO_SCOPE_MISMATCH("catalogo-scope-mismatch"),
	NOMENCLADOR_VIGENCIA_OVERLAP("nomenclador-vigencia-overlap"),
	CATALOGO_SOLICITUD_DUPLICADA("catalogo-solicitud-duplicada"),
	CATALOGO_SOLICITUD_YA_RESUELTA("catalogo-solicitud-ya-resuelta"),

	// --- Invitacion a colaborar (M05) ------------------------------------------------------
	INVITACION_PENDIENTE_DUPLICADA("invitacion-pendiente-duplicada"),
	INVITACION_VENCIDA("invitacion-vencida"),
	INVITACION_YA_RESUELTA("invitacion-ya-resuelta"),
	COLABORADOR_YA_VINCULADO("colaborador-ya-vinculado"),

	// --- Disponibilidad profesional, excepciones y calendario de sede (M05, AKINE-02.04) -----
	/** El bloque pedido se pisa con otro bloque activo del mismo profesional en esa sede. */
	BLOQUE_SOLAPADO("bloque-solapado"),
	/**
	 * Una franja del profesional se sale del horario general de la sede (409, regla del 08/11/2026).
	 * Lleva {@code franjasFueraDeHorario}: indice, dia, horas pedidas y el horario de la sede ese dia.
	 */
	FRANJA_FUERA_DEL_HORARIO_DE_SEDE("franja-fuera-del-horario-de-sede"),
	/**
	 * El horario nuevo de la sede deja afuera franjas de profesionales y el pedido no dijo que hacer
	 * con ellas (409). Lleva {@code franjasDeProfesionales}; se reenvia con
	 * {@code franjasFueraDelHorario = RECORTAR} o {@code CONSERVAR}.
	 */
	FRANJAS_DE_PROFESIONALES_FUERA_DEL_HORARIO("franjas-de-profesionales-fuera-del-horario"),
	/** El bloque esta dado de baja y la operacion exige uno vigente. */
	BLOQUE_INACTIVO("bloque-inactivo"),
	/** El bloque ya estaba dado de baja. */
	BLOQUE_ALREADY_INACTIVE("bloque-already-inactive"),
	/** La membership existe en el tenant pero no habilita a atender en ESA sede (RN-M05-001). */
	PROFESIONAL_NO_VINCULADO("profesional-no-vinculado"),
	/**
	 * La ventana {@code [desde, hasta)} supera el tope consultable (400).
	 *
	 * <p>Lleva {@code maximoDias} como propiedad extra, y no es decoracion: es lo que le permite
	 * a la pantalla recortar la ventana sola en vez de mostrarle un error al usuario.
	 */
	VENTANA_DEMASIADO_AMPLIA("ventana-demasiado-amplia"),
	/** La excepcion de disponibilidad ya estaba dada de baja. */
	EXCEPCION_ALREADY_INACTIVE("excepcion-already-inactive"),

	// --- Servicio global y oferta por consultorio (M27, AKINE-02.06) ------------------------
	/** Ya existe un servicio VIGENTE con ese codigo en el catalogo global. */
	SERVICIO_CODIGO_TAKEN("servicio-codigo-taken"),
	/** Ya existe un servicio VIGENTE con ese nombre. Comparado sin mayusculas ni acentos. */
	SERVICIO_NOMBRE_TAKEN("servicio-nombre-taken"),
	/**
	 * El servicio esta dado de baja y la operacion exige uno vigente.
	 *
	 * <p>Es el 409 de RF-M27-002: la baja de un servicio global NO cascadea sobre las ofertas
	 * que ya lo referencian —siguen operando—, lo que impide es crear ofertas nuevas sobre el.
	 */
	SERVICIO_INACTIVO("servicio-inactivo"),
	/** El servicio ya estaba dado de baja. */
	SERVICIO_ALREADY_INACTIVE("servicio-already-inactive"),
	/** Ya existe una oferta VIGENTE con ese nombre comercial en esa sede. */
	OFERTA_NOMBRE_COMERCIAL_TAKEN("oferta-nombre-comercial-taken"),
	/** El centro ya tiene vigente esa práctica del catálogo (V83; del centro desde V86). */
	PRACTICA_YA_HABILITADA_EN_SEDE("practica-ya-habilitada-en-sede"),
	/** La oferta esta dada de baja: no admite ediciones. Sus historicos siguen resolviendo. */
	OFERTA_INACTIVA("oferta-inactiva"),
	/** La oferta ya estaba dada de baja. */
	OFERTA_ALREADY_INACTIVE("oferta-already-inactive"),
	/**
	 * B-3 (RF-M16-009): ya hay un precio particular activo de la oferta cuyo periodo se pisa con el
	 * pedido. Lo produce el servicio bajo el lock de la oferta, nunca un indice.
	 */
	PRECIO_PARTICULAR_SOLAPADO("precio-particular-solapado"),
	/** B-3: el precio particular esta dado de baja; no admite cambios ni otra baja. */
	PRECIO_PARTICULAR_INACTIVO("precio-particular-inactivo"),
	/** La sede existe y es accesible, pero su estado no admite operar sobre ella. */

	/**
	 * La oferta existe pero no puede agendar en ningun dia de la ventana pedida (M12).
	 *
	 * <p><b>409 y no 404 a proposito.</b> La oferta existe y quien pregunta la esta viendo en la
	 * lista; un 404 mandaria a la pantalla a decir "no encontrada" sobre algo que el usuario tiene
	 * delante. El motivo —de baja, o vigencia fuera de la ventana— viaja en el {@code detail} para
	 * que la pantalla pueda ofrecer la accion correcta: reactivar la oferta, o mover la fecha.
	 */
	OFERTA_NO_AGENDABLE("oferta-no-agendable"),

	// --- Turnos (M12) ----------------------------------------------------------------------
	/**
	 * El hueco pedido dejo de existir entre que la pantalla lo mostro y el usuario confirmo.
	 *
	 * <p>Distinto de {@link #SLOT_COMPLETO}: aca el slot no existe —cerraron el dia, cambio el
	 * horario, se cayo la habilitacion— y la pantalla tiene que RECARGAR la agenda. Con
	 * {@code slot-completo} el horario sigue ahi y lo que corresponde es ofrecer el siguiente.
	 * Dos acciones distintas exigen dos tipos distintos; un {@code conflict} generico obligaria al
	 * cliente a adivinar leyendo prosa en castellano.
	 */
	SLOT_NO_DISPONIBLE("slot-no-disponible"),
	/** El slot existe y ya no tiene cupo. Lleva {@code cupoTotal}. Ver {@link #SLOT_NO_DISPONIBLE}. */
	SLOT_COMPLETO("slot-completo"),
	/**
	 * El profesional o el espacio ya tienen otro turno que se CRUZA con el intervalo pedido.
	 *
	 * <p>Se cruza, no coincide: dos ofertas de duraciones distintas producen slots que no caen en
	 * la misma grilla. Lleva {@code recurso} para que la pantalla distinga "el profesional esta
	 * ocupado" de "no queda ningun box", que llevan a acciones distintas.
	 */
	RECURSO_OCUPADO("recurso-ocupado"),
	/**
	 * La franja ya tiene todos los sobreturnos que la sede admite (politica de agenda, V56). Lleva
	 * {@code tope}; con {@code 0} la sede no admite sobreturnos y la pantalla no ofrece la accion.
	 */
	SOBRETURNO_TOPE_ALCANZADO("sobreturno-tope-alcanzado"),
	/**
	 * El plan no tiene sesiones por programar para esa prestacion. Lleva {@code pendientes} y
	 * {@code pedidas}: la pantalla dice cuantas quedan en vez de "no se puede".
	 */
	PLAN_SIN_SESIONES("plan-sin-sesiones"),
	/** El caso o el plan del turno son de otra persona, estan cerrados o no incluyen la prestacion. */
	CONTEXTO_CLINICO_INVALIDO("contexto-clinico-invalido"),
	/** El box elegido a mano no esta habilitado para la oferta, no esta en servicio o es de otra sede. */
	ESPACIO_NO_ELEGIBLE("espacio-no-elegible"),
	/** La entrada de la lista de espera ya se asigno o se descarto. */
	LISTA_DE_ESPERA_CERRADA("lista-de-espera-cerrada"),
	/**
	 * El bloqueo deja afuera turnos pendientes y no se confirmo. Lleva {@code turnosAfectados}: no se
	 * guarda en silencio un bloqueo que deja turnos en conflicto (TURNO.md §22).
	 */
	BLOQUEO_CON_TURNOS_AFECTADOS("bloqueo-con-turnos-afectados"),
	/**
	 * La persona existe en el padron pero no tiene perfil de paciente vigente.
	 *
	 * <p>RF-M07-010: una Persona no es un Paciente. La reserva no activa el perfil en silencio, asi
	 * que la pantalla tiene que ofrecer activarlo como una accion propia.
	 */
	PERSONA_SIN_PERFIL_PACIENTE("persona-sin-perfil-paciente"),

	// --- Ciclo de vida del turno (M12, AKINE-05.03) ------------------------------------------
	/**
	 * La transicion pedida no existe en la maquina de estados del turno, o su ventana no la admite.
	 *
	 * <p>Un solo tipo para las dos familias —"ya esta cancelado" y "ya empezo"— con el
	 * {@code motivo} como propiedad extra: para la pantalla el desenlace es el mismo, refrescar el
	 * turno y explicar por que no se puede, y publicar dos tipos obligaria al cliente a manejar dos
	 * codigos para una misma accion imposible.
	 */
	TURNO_TRANSICION_NO_PERMITIDA("turno-transicion-no-permitida"),
	/**
	 * El turno tiene una Sesion registrada: no se cancela, no se mueve y no se marca ausente.
	 *
	 * <p>Distinto del anterior porque lleva a otra accion: no hay nada que refrescar, hay una
	 * atencion que resolver. DP-05 mantiene separadas las dos maquinas de estado y ninguna
	 * transicion administrativa puede borrar la prueba de que la atencion ocurrio.
	 */
	TURNO_CON_ATENCION("turno-con-atencion"),

	/** La atencion del turno ya se cerro: la practica no se cambia (V83). */
	TURNO_CON_ATENCION_CERRADA("turno-con-atencion-cerrada"),

	// --- Recepcion (M13, E-4) ----------------------------------------------------------------
	/**
	 * La recepcion del turno no admite la transicion en su estado actual, o no hay ninguna
	 * recepcion abierta (DP-16). Lleva {@code motivo}.
	 *
	 * <p>Aparte de {@link #TURNO_TRANSICION_NO_PERMITIDA} porque son dos maquinas de estado (DP-05):
	 * la pantalla refresca la recepcion, no el turno.
	 */
	RECEPCION_TRANSICION_NO_PERMITIDA("recepcion-transicion-no-permitida"),
	/**
	 * El centro exige cobrar antes de atender y el turno no tiene anticipo (409, RQ-REC-04). Lleva
	 * {@code importeSugerido} y {@code moneda} cuando se pudieron calcular. Se resuelve cobrando, o
	 * repitiendo el pedido con {@code motivoSinCobro} quien administra la sede.
	 */
	COBRO_PREVIO_PENDIENTE("cobro-previo-pendiente"),

	// --- Atencion (M14) --------------------------------------------------------------------
	/**
	 * El turno existe pero no habilita una atencion: esta dado de baja, o lo atiende otro
	 * profesional. Lleva {@code motivo}, porque cada caso lleva a una accion distinta.
	 */
	TURNO_NO_ATENDIBLE("turno-no-atendible"),
	/**
	 * Alguien intenta guardar en la sesion de otro profesional.
	 *
	 * <p><b>409 y no 403 a proposito.</b> Quien opera SI tiene {@code sesion:register}: lo que no
	 * tiene es la propiedad de esa atencion. Un 403 mandaria al usuario a pedir un permiso que ya
	 * tiene. Es una regla de propiedad, no de autorizacion.
	 */
	SESION_AJENA("sesion-ajena"),
	/**
	 * Se intenta editar una atencion ya cerrada.
	 *
	 * <p>Corregirla es una ENMIENDA con su actor y su motivo, y desde AKINE-06.06 la enmienda
	 * existe: lo que este tipo dice es que <b>el camino elegido no es el correcto</b>, no que la
	 * correccion sea imposible. Lo que corresponde ofrecer es enmendar, que exige motivo y deja
	 * una version en el historial.
	 */
	SESION_CERRADA("sesion-cerrada"),
	/**
	 * Se intenta enmendar una sesion que todavia esta abierta (409). AKINE-06.06.
	 *
	 * <p>Es el espejo de {@link #SESION_CERRADA} y tiene tipo propio porque lleva a <b>otra
	 * accion</b>: aca lo que corresponde es guardar normalmente —evaluacion o borrador—, que ni
	 * exige motivo ni deja una version. Un unico {@code conflict} para las dos situaciones
	 * obligaria a la pantalla a adivinar cual de los dos botones ofrecer.
	 *
	 * <p>Enmendar una sesion abierta ademas produciria una version de algo que todavia esta
	 * cambiando, y el historial clinico pasaria a registrar tipeos en vez de correcciones.
	 */
	SESION_NO_CERRADA("sesion-no-cerrada"),
	/**
	 * La practica de un tratamiento no es una tecnica (400). Turno por practica (V83): en la
	 * atencion se registran tecnicas, que no se cobran; lo que se cobra es la practica del turno.
	 */
	PRACTICA_NO_ES_TECNICA("practica-no-es-tecnica"),

	// --- Deuda (M18) -----------------------------------------------------------------------
	/** La obligacion ya estaba anulada. Anular dos veces no es idempotente: es un error. */
	OBLIGACION_ALREADY_ANULADA("obligacion-already-anulada"),
	/**
	 * Se intenta anular una deuda que ya tiene cobros imputados. Lleva {@code yaCobrado}.
	 *
	 * <p>Anular lo que ya se cobro dejaria plata en la caja sin ninguna deuda que la justifique y
	 * el arqueo del dia no cerraria. Lo que corresponde es una devolucion, que es M19.
	 */
	OBLIGACION_CON_COBROS("obligacion-con-cobros"),
	/**
	 * Se intenta anular desde la cuenta corriente la deuda de la venta de un pase o de un abono
	 * (409, AKINE-08.09). Esa deuda se anula anulando el pase, que anula las dos cosas juntas: sola
	 * dejaria el pase vivo y sin pagar. Lleva {@code obligacionId}, {@code paseId} y {@code origen}.
	 */
	OBLIGACION_DE_VENTA("obligacion-de-venta"),

	// --- Cobros (M19) ----------------------------------------------------------------------
	/**
	 * La suma de los medios, o la de las imputaciones, no da el total del cobro.
	 *
	 * <p>Son invariantes de RN-M19 que ninguna constraint puede expresar —MySQL no admite
	 * subconsultas en un CHECK— asi que las verifica la aplicacion. Lleva {@code esperado} y
	 * {@code recibido} para que la pantalla muestre la diferencia en vez de un mensaje generico.
	 */
	COBRO_NO_CUADRA("cobro-no-cuadra"),
	/**
	 * Se intento imputar mas de lo que la deuda debe.
	 *
	 * <p>Es el desenlace legitimo de una carrera: otro cobro se llevo la plata entre que la
	 * pantalla mostro la cuenta corriente y el operador confirmo. Reintentar con la cuenta
	 * recargada es la accion correcta.
	 */
	SALDO_INSUFICIENTE("saldo-insuficiente"),
	/** La deuda esta anulada, ya pagada, o es de otra persona. Lleva {@code motivo}. */
	OBLIGACION_NO_COBRABLE("obligacion-no-cobrable"),
	/**
	 * El cobro esta anulado y la operacion exige uno vigente (409). F-3.
	 *
	 * <p>Cubre anularlo dos veces —revertiria la caja dos veces— e imputar o reintegrar el saldo a
	 * favor de un cobro anulado, que es plata que la anulacion ya devolvio.
	 */
	COBRO_ANULADO("cobro-anulado"),
	/**
	 * Se pide la factura de un cobro y el centro no tiene ARCA lista: faltan CUIT, condicion o punto
	 * de venta, o el certificado del ambiente real no esta vigente (409). ARCA, fase 2.
	 */
	ARCA_NO_CONFIGURADA("arca-no-configurada"),
	/** La nota de credito se emite para un cobro anulado y este sigue vigente (409). ARCA, fase 2. */
	COBRO_NO_ANULADO("cobro-no-anulado"),
	/** Se reenvia un comprobante por correo y el paciente no tiene correo cargado (409). 08/12/2026. */
	PACIENTE_SIN_CORREO("paciente-sin-correo"),
	/**
	 * Se intenta anular un cobro que ya reintegro parte de su saldo a favor (409). F-3.
	 *
	 * <p>La anulacion revierte los ingresos del cobro por entero: lo ya devuelto saldria del cajon
	 * dos veces.
	 */
	COBRO_CON_REINTEGROS("cobro-con-reintegros"),
	/**
	 * Se intenta imputar o reintegrar mas saldo a favor del que el cobro tiene (409). F-3. Lleva
	 * {@code disponible} e {@code importeIntentado}.
	 *
	 * <p>Es el desenlace legitimo de una carrera sobre el mismo anticipo, como
	 * {@link #SALDO_INSUFICIENTE} lo es sobre la misma deuda: recargar y reintentar.
	 */
	SALDO_A_FAVOR_INSUFICIENTE("saldo-a-favor-insuficiente"),
	/**
	 * El turno no admite un prepago (409). AKINE E-6. No es de la persona que paga, o ya no es una
	 * reserva viva (cancelado o ausente).
	 */
	PREPAGO_NO_ADMITIDO("prepago-no-admitido"),
	/**
	 * El turno ya tiene un prepago vigente (409). AKINE E-6. Lleva {@code cobroId} cuando se lo pudo
	 * determinar. Para cobrar otro, primero se anula el vigente.
	 */
	PREPAGO_YA_REGISTRADO("prepago-ya-registrado"),
	CONSULTORIO_NO_OPERABLE("consultorio-no-operable"),

	// --- Personas y perfiles de paciente (M07, AKINE-03.01) ---------------------------------
	/**
	 * Ya existe una persona VIGENTE con ese documento en la organizacion.
	 *
	 * <p>Invariante DURO: no se puede confirmar ni saltear. Lleva {@code personaExistenteId} como
	 * propiedad extra cuando se lo pudo determinar, para que la pantalla ofrezca abrir la ficha
	 * que ya existe en vez de dejar al operador sin salida.
	 */
	PERSONA_DOCUMENTO_TAKEN("persona-documento-taken"),
	/**
	 * El alta coincide con personas ya registradas y nadie confirmo que sea otra distinta.
	 *
	 * <p>Es una ADVERTENCIA, no un invariante: reenviar el alta con {@code confirmaPosibleDuplicado}
	 * la acepta. Es RN-M07-001 —busqueda previa a la creacion— hecho cumplir por el backend. Lleva
	 * {@code candidatos} como propiedad extra, con los ids que coinciden.
	 */
	PERSONA_POSIBLE_DUPLICADO("persona-posible-duplicado"),
	/** La persona esta dada de baja y la operacion exige una vigente. Se sigue leyendo con 200. */
	PERSONA_INACTIVA("persona-inactiva"),

	// --- Adjuntos administrativos (M25, AKINE-03.02) -----------------------------------------
	/**
	 * El archivo no pasa la validacion de tipo o de tamano (400).
	 *
	 * <p><b>Un solo tipo para las dos familias</b>, con {@code motivo} —{@code TIPO_NO_PERMITIDO} o
	 * {@code DEMASIADO_GRANDE}— como propiedad extra. Para la pantalla el desenlace es el mismo:
	 * decir por que ese archivo no entra y pedir otro. Mismo criterio que
	 * {@link #TURNO_TRANSICION_NO_PERMITIDA}.
	 *
	 * <p>400 y no 415: el tipo declarado del request es correcto —es {@code multipart/form-data}—
	 * y lo que se rechaza es el CONTENIDO de una de sus partes.
	 */
	ARCHIVO_NO_ACEPTADO("archivo-no-aceptado"),
	/**
	 * La metadata del adjunto existe pero el almacenamiento no tiene su contenido (409, no 404).
	 *
	 * <p>La fila esta y se sigue listando. Un 404 le diria al operador que el documento no existe y
	 * lo empujaria a volver a subirlo bajo una ficha que todavia afirma tenerlo.
	 */
	ADJUNTO_NO_DISPONIBLE("adjunto-no-disponible"),
	/** El adjunto ya estaba dado de baja. Se sigue descargando; no se reclasifica. */
	ADJUNTO_INACTIVO("adjunto-inactivo"),
	// --- Financiadores y planes de cobertura (M15, AKINE-03.03) -----------------------------
	/** Ya existe un financiador VIGENTE con ese codigo en la organizacion. */
	FINANCIADOR_CODIGO_TAKEN("financiador-codigo-taken"),
	/** Ya existe un financiador VIGENTE con ese nombre en la organizacion. */
	FINANCIADOR_NOMBRE_TAKEN("financiador-nombre-taken"),
	/**
	 * Ya existe un financiador VIGENTE con ese CUIT en la organizacion.
	 *
	 * <p>Es un {@code type} propio y no una variante del de codigo: quien lo recibe tiene que
	 * entender que la obra social ya esta cargada con OTRO codigo, no que eligio mal el suyo.
	 */
	FINANCIADOR_CUIT_TAKEN("financiador-cuit-taken"),
	/**
	 * El financiador esta dado de baja y la operacion exige uno vigente.
	 *
	 * <p>Es el 409 que hace visible que la baja de un financiador NO cascadea: sus planes y las
	 * coberturas ya firmadas siguen resolviendo, y lo que se impide es crear planes NUEVOS bajo
	 * el. Mismo par, y mismo razonamiento, que {@link #SERVICIO_INACTIVO} en M27.
	 */
	FINANCIADOR_INACTIVO("financiador-inactivo"),
	/** El financiador ya estaba dado de baja. No existe la reactivacion. */
	FINANCIADOR_ALREADY_INACTIVE("financiador-already-inactive"),
	/** Ya existe un plan VIGENTE con ese codigo en ESE financiador. El alcance es el financiador. */
	PLAN_COBERTURA_CODIGO_TAKEN("plan-cobertura-codigo-taken"),
	/** Ya existe un plan VIGENTE con ese nombre en ese financiador. */
	PLAN_COBERTURA_NOMBRE_TAKEN("plan-cobertura-nombre-taken"),
	/** El plan esta dado de baja: no admite ediciones. Sus coberturas historicas resuelven. */
	PLAN_COBERTURA_INACTIVO("plan-cobertura-inactivo"),
	/** El plan ya estaba dado de baja. */
	PLAN_COBERTURA_ALREADY_INACTIVE("plan-cobertura-already-inactive"),

	// --- Coberturas del paciente (M08, AKINE-03.04) -----------------------------------------
	// El "no es paciente" reusa PERSONA_SIN_PERFIL_PACIENTE, que 05.02 ya declaro para la reserva
	// de turnos: es la MISMA condicion —RF-M07-010, una Persona no es un Paciente— y darle un
	// type propio obligaria al frontend a manejar dos codigos para la misma accion.
	/**
	 * El plan no se puede elegir para esa fecha (RN-M08-002, RN-M15-002).
	 *
	 * <p>Junta CINCO causas a proposito —el plan no existe, es de otro tenant, esta dado de baja,
	 * su financiador esta dado de baja, o la fecha cae fuera de su vigencia— y las responde igual.
	 * Distinguirlas volveria el alta de cobertura un oraculo del catalogo ajeno: bastaria recorrer
	 * ids para saber que planes tiene cargados otro centro del SaaS.
	 */
	PLAN_NO_SELECCIONABLE("plan-no-seleccionable"),
	/**
	 * El paciente ya tiene una cobertura activa del MISMO plan con la vigencia solapada.
	 *
	 * <p>Es un duplicado, no una segunda cobertura. Lleva {@code coberturaExistenteId}. <b>Dos
	 * coberturas de financiadores distintos solapadas NO producen este error</b>: obra social y
	 * prepaga a la vez es el caso normal.
	 */
	COBERTURA_SUPERPUESTA("cobertura-superpuesta"),
	/**
	 * Ya hay otra cobertura principal activa con la vigencia solapada. Lleva
	 * {@code coberturaPrincipalId}.
	 *
	 * <p>Con dos principales el mismo dia la seleccion vigente deja de ser determinista, y el
	 * desempate que habria que inventar no se podria explicar en el mostrador.
	 */
	COBERTURA_PRINCIPAL_SUPERPUESTA("cobertura-principal-superpuesta"),
	/** La cobertura esta dada de baja: no admite ediciones. Se sigue leyendo con 200. */
	COBERTURA_INACTIVA("cobertura-inactiva"),
	/** La cobertura ya estaba dada de baja. No existe la reactivacion. */
	COBERTURA_ALREADY_INACTIVE("cobertura-already-inactive"),
	// =================================================================================
	// M16 — convenios y aranceles (AKINE-03.05)
	// =================================================================================

	/** Ya existe un convenio VIGENTE con ese codigo en esa sede. El alcance es la sede. */
	CONVENIO_CODIGO_TAKEN("convenio-codigo-taken"),
	/**
	 * Ya existe un convenio de esa (sede, financiador, plan) cuyo periodo se pisa con el pedido
	 * (RN-M16-002).
	 *
	 * <p><b>Es el {@code type} que define AKINE-03.05.</b> No lo produce ningun unique y no podria:
	 * dos periodos que se cruzan no comparten ningun valor de columna. Lo produce el servicio
	 * despues de tomar el lock de {@code convenio_lock}, que es lo unico que garantiza que dos
	 * escrituras concurrentes no lo esquiven las dos.
	 */
	CONVENIO_SOLAPADO("convenio-solapado"),
	/** El convenio esta dado de baja: no admite ediciones ni aranceles nuevos. */
	CONVENIO_INACTIVO("convenio-inactivo"),
	/** El convenio ya estaba dado de baja. No existe la reactivacion. */
	CONVENIO_ALREADY_INACTIVE("convenio-already-inactive"),

	/** Ya existe una regla de cobertura de la misma combinacion con vigencia superpuesta (V65). */
	REGLA_COBERTURA_SOLAPADA("regla-cobertura-solapada"),

	// --- Ordenes, autorizaciones y documentacion administrativa (M17, AKINE-03.06) ---

	ORDEN_INACTIVA("orden-inactiva"),
	ORDEN_ALREADY_INACTIVE("orden-already-inactive"),
	AUTORIZACION_INACTIVA("autorizacion-inactiva"),
	AUTORIZACION_ALREADY_INACTIVE("autorizacion-already-inactive"),
	AUTORIZACION_SUPERPUESTA("autorizacion-superpuesta"),
	AUTORIZACION_TRANSICION_NO_PERMITIDA("autorizacion-transicion-no-permitida"),
	DOCUMENTO_NUMERO_TAKEN("documento-numero-taken"),

	// --- Timeline, entradas clinicas y adjuntos clinicos (M09/M25, AKINE-04.02) -------------
	/**
	 * La entrada clinica no existe, es de otro tenant, o es de otra historia (404).
	 *
	 * <p>Las tres causas colapsan en un solo {@code type} <b>y en un solo status</b>, que es la
	 * regla de 01.01 llevada al modulo donde mas pesa: un 403 confirmaria que la fila existe, y
	 * probar ids consecutivos alcanzaria para censar cuantas entradas clinicas tiene otro centro.
	 * Deja de ser aislamiento y pasa a ser privacidad.
	 *
	 * <p>Es un {@code type} propio y no {@link #NOT_FOUND} porque la pantalla que lo recibe tiene
	 * una accion distinta segun QUE falto: si falto la historia, vuelve al padron; si falto la
	 * entrada, refresca el listado que la mostraba hace un segundo.
	 */
	ENTRADA_CLINICA_NO_ACCESIBLE("entrada-clinica-no-accesible"),
	/**
	 * La entrada clinica esta dada de baja y no admite contenido nuevo (409, no 404).
	 *
	 * <p>La entrada sigue siendo consultable por su id —eso es lo que distingue "no lo muestres"
	 * de "no existio"—, lo que no admite es una enmienda: produciria una version que nadie va a
	 * leer, porque la entrada ya salio del timeline. Para dejar constancia se registra una entrada
	 * nueva, que es otra operacion.
	 */
	ENTRADA_CLINICA_INACTIVA("entrada-clinica-inactiva"),
	/**
	 * Se intento enmendar sin declarar por que (400, no 409).
	 *
	 * <p>No hay conflicto de estado: la entrada esta vigente y el actor tiene permiso. Falta un
	 * dato del pedido, y un 409 mandaria al profesional a reintentar el mismo cuerpo, que falla
	 * exactamente igual. Sin motivo, una enmienda es indistinguible de una correccion de tipeo y
	 * el historial deja de servir para lo unico que sirve (RF-M09-006, RN-M09-004).
	 */
	ENMIENDA_SIN_MOTIVO("enmienda-sin-motivo"),
	/**
	 * El acceso clinico exige declarar un motivo y el pedido no lo trajo (403). DP-03.
	 *
	 * <p>Quien opera <b>si</b> tiene {@code hc:read} o {@code hc:write}: lo que falta es relacion
	 * asistencial con el paciente o un motivo en la cabecera {@code X-Justificacion-Acceso}. Es un
	 * {@code type} propio y no {@link #FORBIDDEN} porque el remedio es el opuesto: con
	 * {@code forbidden} no hay nada que el usuario pueda hacer salvo pedir un permiso; con este, la
	 * pantalla pide el motivo y reintenta el mismo pedido. Antes del contrato 0.107.0 viajaba como
	 * {@code forbidden} con la extension {@code requiereJustificacion}, que se sigue enviando para
	 * no romper a quien la lea. 403 y nunca 401: el interceptor del frontend borra el token ante
	 * un 401.
	 */
	JUSTIFICACION_DE_ACCESO_REQUERIDA("justificacion-de-acceso-requerida"),
	/**
	 * El adjunto clinico no existe, es de otro tenant, o es de otra historia (404).
	 *
	 * <p>Mismo criterio y mismo motivo que {@link #ENTRADA_CLINICA_NO_ACCESIBLE}. Tambien lo
	 * emite el alta que apunta a una entrada que no es de esta historia: podria ser un 400 —el
	 * dato es incoherente— y es 404 deliberadamente, porque un 400 distinguiria "esa entrada no
	 * existe" de "existe pero es de otro paciente".
	 */
	ADJUNTO_CLINICO_NO_ACCESIBLE("adjunto-clinico-no-accesible"),
	/**
	 * El adjunto clinico esta dado de baja y la operacion exige uno vigente (409).
	 *
	 * <p><b>Se sigue descargando.</b> Negar la descarga convertiria la baja logica en un borrado
	 * con otro nombre, que es lo que la regla maestra 10 prohibe. Lo unico que un adjunto de baja
	 * no admite es reclasificarse.
	 */
	ADJUNTO_CLINICO_INACTIVO("adjunto-clinico-inactivo"),
	/** DP-47: dar de baja un dato declarado que ya reviso un profesional (409). Lo da de baja el profesional desde la historia. */
	DATO_DECLARADO_REVISADO("dato-declarado-revisado"),
	/** DP-47: revisar un dato que no es declarado (409). Lo que carga el profesional no lleva revision. */
	DATO_NO_DECLARADO("dato-no-declarado"),
	/**
	 * DP-47: declarar un archivo que ya esta en la historia, cargado por un profesional (409). No
	 * nombra al existente: quien declara no lee lo que cargo el profesional.
	 */
	ADJUNTO_YA_EN_HISTORIA("adjunto-ya-en-historia"),
	/** Ficha de ingreso: la enfermedad que se declara ya la cargo un profesional. Sin datos del existente. */
	DATO_YA_EN_HISTORIA("dato-ya-en-historia"),
	/**
	 * La metadata del adjunto clinico existe pero el almacenamiento no tiene su contenido (409).
	 *
	 * <p>409 y no 404: la fila esta y quien pregunta la esta viendo en la lista. Un 404 le diria
	 * al profesional que el estudio no existe y lo empujaria a pedirselo de nuevo al paciente bajo
	 * una historia que todavia afirma tenerlo. Par exacto de {@link #ADJUNTO_NO_DISPONIBLE} en el
	 * lado administrativo; son {@code type} distintos porque son modulos, permisos y auditorias
	 * distintas.
	 */
	ADJUNTO_CLINICO_NO_DISPONIBLE("adjunto-clinico-no-disponible"),
	/**
	 * El cursor de paginacion del timeline no se pudo decodificar (400).
	 *
	 * <p>El cursor es opaco y la unica forma legitima de obtener uno es haber leido la pagina
	 * anterior, asi que uno que no parsea o lo construyo un cliente a mano o lo trunco por el
	 * camino. <b>No se reinterpreta como "primera pagina"</b>: contestar la primera pagina ante un
	 * cursor roto haria que un cliente con un bug de paginacion recorriera la misma pagina para
	 * siempre sin que nadie lo note.
	 */
	CURSOR_INVALIDO("cursor-invalido"),

	// --- Caso Clinico (M10, AKINE-04.03) ----------------------------------------------------
	/**
	 * El caso clinico no existe, es de otro tenant, o es de otra historia (404).
	 *
	 * <p>Mismo criterio y mismo motivo que {@link #ENTRADA_CLINICA_NO_ACCESIBLE}: las tres causas
	 * colapsan en un solo {@code type} y en un solo status. Un 403 confirmaria que la fila existe,
	 * y probar ids consecutivos alcanzaria para censar cuantos casos clinicos tiene otro centro
	 * del SaaS — que deja de ser aislamiento y pasa a ser privacidad.
	 */
	CASO_CLINICO_NO_ACCESIBLE("caso-clinico-no-accesible"),
	/**
	 * El caso esta cerrado y la operacion exige uno activo (409, no 404 y no 403).
	 *
	 * <p>El caso existe y se sigue leyendo entero con todo su historial —eso distingue "termino"
	 * de "no existio"— y quien opera SI tiene {@code hc:write}: lo que no admite la operacion es el
	 * estado. La accion que la pantalla tiene que ofrecer es <b>reabrir con motivo</b>, que queda
	 * en el historial (RF-M10-006). Editar en silencio un caso terminado es historia clinica
	 * reescrita, y ADR-0011 lo prohibe.
	 */
	CASO_CLINICO_CERRADO("caso-clinico-cerrado"),
	/**
	 * El alta coincide con un caso ACTIVO de la misma historia y la misma oferta (409).
	 *
	 * <p>Es una <b>advertencia</b>, no un invariante: RN-M10-002 admite varios casos activos, y
	 * reenviar el alta con {@code confirmaPosibleDuplicado} la acepta. Lleva {@code candidatos} con
	 * los ids que coinciden, sin los cuales el 409 seria un callejon. Mismo mecanismo, y misma
	 * pantalla, que {@link #PERSONA_POSIBLE_DUPLICADO} en el alta de Persona.
	 *
	 * <p><b>Es un tipo distinto de {@link #CONCURRENT_MODIFICATION} y tiene que serlo:</b> este se
	 * resuelve confirmando y aquel releyendo. Un solo tipo para los dos obligaria al cliente a
	 * adivinar cual de las dos acciones corresponde leyendo prosa en castellano.
	 */
	CASO_CLINICO_POSIBLE_DUPLICADO("caso-clinico-posible-duplicado"),
	/**
	 * Se intento cerrar o reabrir un caso sin declarar por que (400, no 409).
	 *
	 * <p>No hay conflicto de estado: falta un dato del pedido, y un 409 mandaria al profesional a
	 * reintentar el mismo cuerpo, que falla igual. Sin motivo, un cierre es indistinguible de un
	 * abandono y el historial deja de servir para lo unico que sirve. Mismo reparto que
	 * {@link #ENMIENDA_SIN_MOTIVO}.
	 */
	CASO_SIN_MOTIVO_DE_CIERRE("caso-sin-motivo-de-cierre"),
	/**
	 * La oferta que motiva el caso no existe en la sede o no esta vigente (409, no 404).
	 *
	 * <p>RN-M10-006: la necesidad de Caso la determina la Oferta efectiva, asi que un caso que
	 * apunta a una oferta que no puede prestarse no tiene sobre que apoyarse. Mismo criterio que
	 * {@link #OFERTA_NO_AGENDABLE}: la oferta existe y quien la eligio la esta viendo en una lista,
	 * asi que lo que corresponde es ofrecerle reactivarla o elegir otra, no decir "no encontrada".
	 */
	OFERTA_NO_VIGENTE("oferta-no-vigente"),

	// --- Plan de Tratamiento (M11, AKINE-04.04) ---------------------------------------------
	/**
	 * El plan pedido no existe dentro del alcance del actor (404).
	 *
	 * <p>Junta "no existe", "es de otro tenant" y "su caso o su historia no resuelven", y es
	 * deliberado: un 403 confirmaria que la fila existe, y probar ids consecutivos alcanzaria para
	 * censar cuantos tratamientos tiene en curso otro centro del SaaS. Mismo criterio que
	 * {@link #CASO_CLINICO_NO_ACCESIBLE}.
	 */
	PLAN_NO_ACCESIBLE("plan-no-accesible"),
	/**
	 * Se intento cambiar el contenido de un plan FINALIZADO (409, no 404 y no 403).
	 *
	 * <p>El plan existe y se sigue leyendo entero, con todas sus versiones —eso distingue "termino"
	 * de "no existio"— y quien opera si tiene {@code hc:write}: lo que no admite cambios es el
	 * estado. La accion que la pantalla tiene que ofrecer es <b>crear un plan nuevo</b>, porque un
	 * plan finalizado no se reabre.
	 */
	PLAN_NO_EDITABLE("plan-no-editable"),
	/**
	 * La transicion pedida no sale del estado en que esta el plan (409).
	 *
	 * <p>Activar un finalizado, reanudar uno que no esta suspendido, suspender un borrador. Lleva
	 * {@code estadoActual} para que la pantalla diga cual era en vez de un mensaje generico.
	 *
	 * <p><b>No</b> cubre los reintentos: suspender lo suspendido o activar lo activo son el mismo
	 * pedido y se responden 200 con el plan tal como quedo.
	 */
	PLAN_TRANSICION_INVALIDA("plan-transicion-invalida"),
	/**
	 * El caso tiene un plan SUSPENDIDO que sigue ocupando el lugar del vigente (409). Lleva
	 * {@code planQueOcupaId} y {@code numeroDelPlanQueOcupa}.
	 *
	 * <p>Activar un plan cuando el que ocupa el lugar esta ACTIVO lo finaliza solo, y eso no
	 * produce este tipo. Un suspendido si: alguien freno ese tratamiento para volver a el, y
	 * finalizarlo en silencio convertiria "el paciente viaja dos meses" en "el tratamiento
	 * termino". La pantalla tiene que ofrecer ir a ese plan y finalizarlo, y para eso viaja su id.
	 */
	PLAN_VIVO_EN_EL_CASO("plan-vivo-en-el-caso"),
	/**
	 * Se intento crear o activar un plan sobre un Caso que ya no esta ACTIVO (409).
	 *
	 * <p>Es un tipo distinto de {@link #CASO_CLINICO_CERRADO} porque lleva a otra accion: aquel lo
	 * emite el Caso cuando alguien quiere editarlo, este lo emite el Plan cuando el Caso que lo
	 * tendria que sostener esta cerrado. Lo que corresponde ofrecer es reabrir el caso con motivo
	 * antes de planificar nada.
	 */
	CASO_NO_ACTIVO("caso-no-activo"),
	/**
	 * Una oferta que se quiso planificar no existe en la sede o no esta habilitada hoy (409).
	 *
	 * <p>Distinto de {@link #OFERTA_NO_VIGENTE}, que es del alta de Caso: aquella pantalla elige
	 * <b>una</b> oferta y esta carga <b>varias</b> de una vez, asi que lleva {@code ofertaId} para
	 * poder señalar cual de todas es la que no entra en vez de rechazar el formulario entero.
	 *
	 * <p>Que la oferta se de de baja <b>despues</b> de planificar no invalida el plan: la baja de un
	 * servicio no cascadea, solo impide crear nuevos.
	 */
	OFERTA_NO_HABILITADA("oferta-no-habilitada"),
	/**
	 * No queda saldo en la autorizacion para el movimiento pedido (409). AKINE-04.05.
	 *
	 * <p>Lo decide la BASE con un {@code UPDATE} condicional —cero filas afectadas—, no un
	 * {@code if} sobre un saldo leido: entre leer el saldo y escribirlo hay una ventana en la que
	 * otra sesion se lleva la ultima unidad.
	 *
	 * <p><b>El cierre de una sesion NUNCA lo emite.</b> La atencion ocurrio, y bloquear el cierre
	 * de una historia clinica porque el financiador se quedo sin cupo es lo que DP-06 prohibe: ahi
	 * el saldo insuficiente es un desenlace registrado, no un error. Este tipo sale por los
	 * caminos que si tienen a alguien a quien avisarle.
	 */
	AUTORIZACION_SIN_SALDO("autorizacion-sin-saldo"),
	/**
	 * La autorizacion no habilita ese dia: vencida, aun no vigente, o no APROBADA (409).
	 *
	 * <p>Vencida <b>no es un estado persistido</b>: se calcula al leer contra la fecha que se
	 * pregunta, porque materializarla exigiria un job y un job que no corre deja autorizaciones
	 * vencidas que el sistema cree vigentes. Lleva {@code fecha} porque "vencida" depende de
	 * cuando se pregunta.
	 */
	AUTORIZACION_VENCIDA("autorizacion-vencida"),
	/**
	 * Ese consumo ya tiene su reversion (409). AKINE-04.05.
	 *
	 * <p>Lo garantiza el unique del ledger: la reversion apunta al <b>mismo</b> origen que el
	 * consumo que compensa, asi que la segunda choca. Eso es lo que hace a la reversion
	 * idempotente en vez de meramente segura.
	 *
	 * <p>Lleva {@code reversionExistenteId} para que la pantalla pueda mostrarla —con su motivo y
	 * su autor— en vez de dejar al operador preguntandose quien lo revirtio.
	 */
	MOVIMIENTO_YA_REVERTIDO("movimiento-ya-revertido"),
	/**
	 * Se pidio revertir un consumo sin declarar por que (400). RF-M17-005.
	 *
	 * <p><b>400 y no 409</b>: no hay ningun estado del sistema que impida la operacion, falta un
	 * dato del pedido. Confundirlos haria que la pantalla ofrezca "reintentar" donde lo que
	 * corresponde es "completa el motivo".
	 */
	REVERSION_SIN_MOTIVO("reversion-sin-motivo"),

	// --- Caja diaria (M20, AKINE-07.03) ------------------------------------------------------
	/**
	 * La sede no tiene una jornada de caja abierta y la operacion exige una (409).
	 *
	 * <p><b>Es el que puede aparecer al registrar un cobro</b>, y no solo en las operaciones de
	 * caja: un cobro que incluye efectivo lo exige. La plata entra al cajon exista o no la jornada,
	 * y si el sistema no sabe a cual pertenece, el arqueo de ese dia no cuadra contra nada. Los
	 * medios que no son efectivo no lo producen: esa plata nunca toco el cajon.
	 *
	 * <p>La pantalla tiene que ofrecer abrir la caja ante este error; si solo dice "no se puede", el
	 * administrativo queda trabado sin entender por que.
	 */
	CAJA_NO_ABIERTA("caja-no-abierta"),
	/**
	 * Ya hay una jornada abierta en esa sede (409). Lleva {@code jornadaAbiertaId}.
	 *
	 * <p>A lo sumo una por sede: dos cajas abiertas sobre el mismo cajon fisico hacen que ningun
	 * arqueo se pueda atribuir. El id viaja para que la pantalla lleve al operador a la jornada que
	 * ya existe en vez de dejarlo sin salida.
	 */
	CAJA_YA_ABIERTA("caja-ya-abierta"),
	/**
	 * La jornada ya estaba cerrada (409). RN-M20-003: una caja cerrada no se edita en silencio.
	 *
	 * <p>Es tambien el desenlace del <b>cierre concurrente</b>: dos cierres simultaneos, el segundo
	 * afecta cero filas. No existe la reapertura — un error se compensa con movimientos en la
	 * jornada abierta hoy.
	 */
	CAJA_CERRADA("caja-cerrada"),
	/**
	 * El saldo teorico cambio entre que el operador empezo a contar y confirmo el cierre (409).
	 * Lleva {@code saldoTeoricoActual}.
	 *
	 * <p><b>Es el control que impide registrar un faltante que nunca existio.</b> Si un cobro en
	 * efectivo entra mientras se cuenta, un cierre ingenuo lo registraria como diferencia y
	 * RN-M20-004 obligaria a justificar por escrito un desvio inventado. La accion correcta es
	 * sumar los billetes que entraron y confirmar contra el numero nuevo.
	 */
	CAJA_SALDO_CAMBIO("caja-saldo-cambio"),
	/**
	 * El egreso dejaria la caja en negativo (409). Lleva {@code saldoDisponible}.
	 *
	 * <p>No es una regla de negocio configurable: un cajon no puede tener menos de cero pesos. Lo
	 * decide una condicion del motor —{@code WHERE saldo_arqueo >= :importe}— y no un {@code if},
	 * asi que dos egresos concurrentes no pueden colarse los dos.
	 */
	CAJA_SALDO_INSUFICIENTE("caja-saldo-insuficiente"),
	/**
	 * El movimiento viene en una moneda distinta de la de la jornada (409).
	 *
	 * <p>Un arqueo que suma pesos con dolares no se puede contar, y convertir exigiria una
	 * cotizacion que es una decision de negocio que nadie tomo.
	 */
	CAJA_MONEDA_DISTINTA("caja-moneda-distinta"),
	/**
	 * Ese movimiento de caja no admite reversion (409). Lleva {@code motivo}.
	 *
	 * <p>Dos causas bajo un solo tipo, porque para la pantalla el desenlace es el mismo: ya fue
	 * revertido, o es una reversion —y una reversion no se revierte, se asienta un movimiento
	 * nuevo—. Es un tipo distinto de {@link #MOVIMIENTO_YA_REVERTIDO}, que es del ledger de
	 * autorizaciones (M17) y no del de caja.
	 */
	MOVIMIENTO_NO_REVERSIBLE("movimiento-no-reversible"),
	/**
	 * El arqueo no cuadra y el cierre no trae motivo (400). RN-M20-004.
	 *
	 * <p><b>400 y no 409</b>: el estado del servidor esta perfecto y lo que falta es un campo del
	 * cuerpo. La diferencia no se rechaza —eso dejaria al centro sin poder cerrar el dia en que
	 * realmente falta plata— y no se ajusta; lo unico que se exige es que alguien escriba por que.
	 */
	CAJA_DIFERENCIA_SIN_MOTIVO("caja-diferencia-sin-motivo"),

	// =================================================================================
	// Presentaciones a financiadores — M21 (AKINE-07.04)
	// =================================================================================

	/**
	 * El lote ya salio del centro: no se le agregan ni se le quitan prestaciones (409).
	 *
	 * <p>Una presentacion confirmada existe del otro lado del mostrador. Lo que corresponde es un
	 * <b>debito</b>, que deja motivo, actor e instante.
	 */
	PRESENTACION_NO_EDITABLE("presentacion-no-editable"),
	/**
	 * La transicion no sale de ese estado (409). Lleva {@code estadoActual} y {@code esperado}.
	 *
	 * <p>Un solo tipo para toda la maquina de estados de M21: para la pantalla el desenlace es
	 * siempre el mismo —refrescar el lote y mirar en que quedo—.
	 */
	PRESENTACION_ESTADO_INVALIDO("presentacion-estado-invalido"),
	/**
	 * Se intento confirmar un lote sin prestaciones (400).
	 *
	 * <p><b>400 y no 409</b>: no hay nada del estado del servidor que haya cambiado; lo que falta
	 * es contenido. Un reclamo por cero pesos ademas consumiria un numero de la serie para no decir
	 * nada.
	 */
	PRESENTACION_VACIA("presentacion-vacia"),
	/**
	 * El lote tiene prestaciones que no se pueden reclamar (409). Lleva {@code hallazgos}.
	 *
	 * <p>La lista entera y no el primero: el administrativo tiene que poder arreglar todo de una
	 * vez, y devolver el primero lo obligaria a reintentar tantas veces como items rotos haya.
	 */
	PRESENTACION_CON_HALLAZGOS("presentacion-con-hallazgos"),
	/**
	 * Esa prestacion ya esta viva en otro lote (409). RN-M21-003. Lleva {@code presentacionId}.
	 *
	 * <p>No lo decide un {@code if} sino el unique sobre la columna generada {@code ocupa_marca}: un
	 * item debitado o anulado <b>libera</b> la obligacion, asi que re-presentar lo rechazado es un
	 * camino normal.
	 */
	OBLIGACION_YA_PRESENTADA("obligacion-ya-presentada"),
	/**
	 * Esa deuda no se le puede reclamar a este financiador, en este lote (409). Lleva
	 * {@code motivo}.
	 *
	 * <p>Anulada, sin saldo, de otro financiador, de otra sede, fuera del periodo o en otra moneda.
	 */
	OBLIGACION_NO_PRESENTABLE("obligacion-no-presentable"),
	/**
	 * El pago o el debito es mayor que lo que queda por explicar del lote (409).
	 *
	 * <p>Lo decide una condicion del motor —{@code WHERE saldo >= :importe}— y no un {@code if}, asi
	 * que un aviso de debito y una transferencia cargados a la vez no pueden colarse los dos y
	 * dejar el saldo en negativo. Lleva {@code saldoDisponible}, que es lo que permite al operador
	 * entender que hubo un debito en vez de reintentar a ciegas.
	 */
	PRESENTACION_SALDO_INSUFICIENTE("presentacion-saldo-insuficiente"),
	/**
	 * Queda plata reclamada sin explicar (409). Lleva {@code residual}.
	 *
	 * <p>Conciliar exige saldo cero. No hay cierre con diferencia: el sistema nombra el residual y
	 * se niega a fingir, y el administrativo registra el debito o el pago que falta.
	 */
	PRESENTACION_NO_CONCILIA("presentacion-no-concilia"),
	/**
	 * Ese item ya no admite un debito (409): ya fue debitado, aceptado o anulado.
	 *
	 * <p>Un segundo debito sobre la misma fila restaria dos veces del saldo del lote por una sola
	 * prestacion rechazada.
	 */
	ITEM_NO_DEBITABLE("item-no-debitable"),
	/**
	 * Ese numero de factura ya esta en otro lote del mismo financiador (409).
	 *
	 * <p>El comprobante es del centro y se emite fuera de AKINE: el sistema no lo genera ni lo
	 * numera, lo registra, y lo unico que puede hacer es impedir que el mismo numero quede asociado
	 * a dos lotes.
	 */
	FACTURA_DUPLICADA("factura-duplicada"),

	// =================================================================================
	// Egresos y pagos a profesionales — M22 (AKINE-07.05)
	//
	// Del lado del egreso tambien son tres cosas: el compromiso (`egreso`), el acto de
	// saldarlo (`pago_egreso`) y el hecho monetario (`movimiento_caja`, reusado de M20).
	// Estos tipos son los del compromiso y del pago; los de la caja se reusan tal cual.
	// =================================================================================

	/**
	 * Se intenta editar un egreso que ya no es borrador (409).
	 *
	 * <p>Confirmar congela beneficiario, importe y comprobante. Un importe que cambiara debajo de
	 * pagos ya asentados haria que el saldo dejara de reconciliar con el ledger de caja
	 * <b>sin que nada fallara</b>.
	 */
	EGRESO_NO_EDITABLE("egreso-no-editable"),
	/** Se intenta confirmar algo que ya no es un borrador (409). */
	EGRESO_NO_CONFIRMABLE("egreso-no-confirmable"),
	/**
	 * Se confirma un egreso sin tipo ni numero de comprobante (<b>400</b>).
	 *
	 * <p>400 y no 409: el estado del servidor esta perfecto y lo que falta es un campo del cuerpo,
	 * mismo criterio que {@link #CAJA_DIFERENCIA_SIN_MOTIVO}. En borrador el comprobante es
	 * opcional a proposito: la liquidacion se arma antes de tener la factura en la mano.
	 */
	EGRESO_SIN_COMPROBANTE("egreso-sin-comprobante"),
	/** El egreso ya estaba anulado (409). Anular no borra: la fila sigue ahi con su motivo. */
	EGRESO_YA_ANULADO("egreso-ya-anulado"),
	/**
	 * Se anula un egreso que todavia tiene pagos vigentes (409).
	 *
	 * <p>Lleva {@code yaPagado}: sin ese numero la pantalla solo puede decir "no se puede", y con
	 * el puede nombrar la accion correcta — anular primero los pagos, que es lo que devuelve la
	 * plata al cajon.
	 */
	EGRESO_CON_PAGOS("egreso-con-pagos"),
	/**
	 * El egreso no admite el pago por su estado (409).
	 *
	 * <p>Un borrador no se paga, un anulado tampoco, y uno saldado no debe nada. <b>Solo un egreso
	 * confirmado puede mover la caja</b>: es como esta etapa lee RN-M22-001.
	 */
	EGRESO_NO_PAGABLE("egreso-no-pagable"),
	/**
	 * El pago excede lo que todavia se debe (409).
	 *
	 * <p>409 y no 400: el importe era valido cuando se compuso y lo que cambio es el estado del
	 * servidor, porque otro pago se llevo el saldo primero.
	 */
	EGRESO_SALDO_INSUFICIENTE("egreso-saldo-insuficiente"),
	/**
	 * Ese comprobante de ese beneficiario ya esta cargado y vigente (409).
	 *
	 * <p>Es el caso borde "factura externa duplicada". La clave del beneficiario entra en la
	 * unicidad porque dos proveedores distintos emiten legitimamente su propia factura numero uno.
	 */
	EGRESO_COMPROBANTE_DUPLICADO("egreso-comprobante-duplicado"),
	/** El pago ya estaba anulado (409). Revertir dos veces sacaria plata del cajon dos veces. */
	PAGO_EGRESO_YA_ANULADO("pago-egreso-ya-anulado"),
	/**
	 * Se crea un egreso contra una membership que no esta vigente (409).
	 *
	 * <p><b>Solo al crear.</b> Confirmar y pagar un egreso cuyo beneficiario ya se desvinculo tiene
	 * que funcionar: lo contrario convertiria una desvinculacion en una forma de no pagar.
	 */
	BENEFICIARIO_NO_VINCULADO("beneficiario-no-vinculado"),

	// --- M23 reportes (AKINE-07.06) -------------------------------------------------

	/**
	 * El periodo pedido no sirve para reportar (400).
	 *
	 * <p>Cubre el rango invertido y la ventana demasiado ancha. Es un tipo propio y no un
	 * {@code validation-error} generico porque la pantalla tiene algo concreto que hacer con el:
	 * acotar el periodo y reintentar. Un {@code validation-error} la obligaria a leer el texto.
	 *
	 * <p>El detalle lleva {@code maximoDias} para que el cliente no tenga que hardcodear la
	 * ventana ni descubrirla probando.
	 */
	RANGO_DE_REPORTE_INVALIDO("rango-de-reporte-invalido"),
	// --- Examen fisico y mediciones (M14/M06, AKINE-06.03) ----------------------------------
	/**
	 * La definicion de medicion no existe, o es contextual de otro tenant (404).
	 *
	 * <p>Las dos causas colapsan en un solo {@code type} y en un solo status, igual que
	 * {@link #CATALOGO_INACTIVE} y compañia: un 403 confirmaria que ese id existe, y bastaria
	 * recorrer numeros para censar que tests propios tiene cargados cada centro del SaaS.
	 *
	 * <p><b>Una definicion dada de baja NO lo produce</b>: se sigue leyendo con 200, porque las
	 * mediciones que ya la usaron tienen que seguir siendo legibles (RN-M06-001, RN-M06-002).
	 *
	 * <p>Lo emiten <b>dos</b> modulos: {@code resource} desde la administracion del catalogo y
	 * {@code encounter} desde el registro de una medicion. Un solo {@code type} para los dos,
	 * porque para el cliente la situacion es la misma. Mismo reparto que
	 * {@link #CASO_CLINICO_CERRADO}.
	 */
	MEDICION_DEFINICION_NO_ACCESIBLE("medicion-definicion-no-accesible"),
	/**
	 * La definicion de medicion esta dada de baja y la operacion exige una vigente (409).
	 *
	 * <p>Es el 409 que hace visible que <b>la baja de una definicion NO cascadea</b>: las
	 * mediciones existentes siguen legibles y siguen entrando en la comparacion, y lo unico que se
	 * impide es registrar nuevas. Mismo par, y mismo razonamiento, que {@link #SERVICIO_INACTIVO}
	 * en M27 y {@link #FINANCIADOR_INACTIVO} en M15.
	 *
	 * <p>409 y no 404: la definicion existe y quien la eligio la esta viendo; lo que corresponde
	 * ofrecer es otro test, no recargar una lista que no cambio.
	 */
	MEDICION_DEFINICION_INACTIVA("medicion-definicion-inactiva"),
	/**
	 * El valor cae fuera del rango que la definicion declara (400). Lleva {@code minimo},
	 * {@code maximo} y {@code valor}.
	 *
	 * <p><b>400 y no 409.</b> Un EVA de 12 en una escala de 0 a 10 es un problema del cuerpo
	 * enviado: no depende de nada que pueda cambiar entre dos peticiones, asi que un 409 —que
	 * sugiere reintentar— mandaria al cliente a repetir algo que va a fallar igual. Mismo reparto
	 * que {@link #ENMIENDA_SIN_MOTIVO}.
	 *
	 * <p><b>Solo se emite AL REGISTRAR.</b> El rango nunca se revalida al leer: una medicion vieja
	 * no se vuelve invalida porque el catalogo estreche el rango despues — fue valida cuando se
	 * tomo, y la version contra la que se valido queda copiada en su fila.
	 */
	MEDICION_FUERA_DE_RANGO("medicion-fuera-de-rango"),
	/**
	 * El valor enviado no es el que admite el tipo de la medida (400). Lleva {@code tipoEsperado}
	 * y {@code motivo}.
	 *
	 * <p>Un solo {@code type} para las dos familias —falta el valor que corresponde, o sobra otro—
	 * con el {@code motivo} como propiedad extra: para la pantalla el desenlace es el mismo, decir
	 * que valor se espera, y publicar dos codigos obligaria al cliente a manejar dos respuestas
	 * para una sola correccion. Mismo criterio que {@link #ARCHIVO_NO_ACEPTADO}.
	 *
	 * <p>Las dos mitades importan: que falte deja una medicion que no mide nada, y que sobre es el
	 * principio de una medicion que despues nadie puede comparar.
	 */
	MEDICION_TIPO_INCOMPATIBLE("medicion-tipo-incompatible"),
	// =================================================================================
	// AKINE-06.04 — Tratamientos realizados y espacios usados (M14/M04/M06)
	// =================================================================================

	/**
	 * El tratamiento no existe, o no es de esa sesion, de ese tenant o de esa sede (404).
	 *
	 * <p>Cross-tenant es 404 y nunca 403: un 403 confirmaria que el id existe y bastaria probar
	 * ids consecutivos para censar las intervenciones de otro centro. En un modulo clinico eso
	 * deja de ser aislamiento de tenant y pasa a ser privacidad.
	 */
	TRATAMIENTO_NO_ACCESIBLE("tratamiento-no-accesible"),

	/**
	 * La practica del catalogo existe pero no se puede elegir hoy (409). RF-M14-005.
	 *
	 * <p><b>409 y no 404</b> porque lleva a otra accion: la practica existe y es visible, fue dada
	 * de baja o esta fuera de su ventana, y lo que corresponde es elegir otra — no buscar el id.
	 * Una practica inexistente o de otro tenant responde {@link #NOT_FOUND}, indistinguibles a
	 * proposito.
	 *
	 * <p>Solo aplica al <b>registrar</b>. Lo ya guardado sigue resolviendo aunque la practica se
	 * de de baja despues (RN-M06-001): para eso el tratamiento guarda el codigo y el nombre
	 * congelados.
	 */
	PRACTICA_NO_UTILIZABLE("practica-no-utilizable"),

	/**
	 * El espacio declarado no estaba operable cuando ocurrio la atencion (409). RF-M04-005.
	 *
	 * <p><b>La vigencia se evalua en el instante de la ATENCION, no en el de la carga.</b>
	 * Evaluarla "ahora" haria que registrar el viernes una atencion del lunes fallara porque el
	 * box se dio de baja el miercoles, y eso es negar un hecho que ocurrio.
	 *
	 * <p><b>No expresa ocupacion ni capacidad</b>, y es deliberado: un tratamiento realizado es un
	 * hecho consumado, y rechazarlo por ocupacion no impide la sobreocupacion —ya paso— sino que
	 * impide documentarla. La ocupacion es regla de RESERVA y su lugar es 05.02.
	 */
	ESPACIO_NO_OPERABLE("espacio-no-operable"),

	/**
	 * El profesional declarado como co-atendiente no tiene membership vigente en esa sede (409).
	 *
	 * <p><b>409 y no 403</b>: quien opera si tiene permiso —es el dueño de la sesion y ya paso el
	 * control—. Lo que no sirve es el dato que declaro. Un 403 mandaria a la pantalla a decir "no
	 * tenes permiso", que es falso y ademas manda al usuario a pedir un permiso que ya tiene.
	 */
	PROFESIONAL_NO_ASIGNABLE("profesional-no-asignable"),

	/**
	 * Un parametro de tratamiento esta mal tipado (400). {@code plan_sesiones.txt} 10.4.
	 *
	 * <p>Es el caso borde que el plan de implementacion nombra: <i>"parametro legado sin
	 * tipo/unidad que debe rechazarse o normalizarse explicitamente"</i>. Se elige <b>rechazar</b>:
	 * normalizar adivinando el tipo es como se cuela un valor de dosificacion clinica interpretado
	 * al reves.
	 *
	 * <p><b>400 y no 409</b>: no hay ningun estado del sistema que impida la operacion, falta o
	 * sobra un dato del pedido. Viaja con la clave del parametro, porque un 400 que no dice cual
	 * de los seis esta mal obliga al usuario a probar de a uno.
	 */
	PARAMETRO_INVALIDO("parametro-invalido"),
	// --- Clases programadas (M28, AKINE-08.01) ----------------------------------------------
	/**
	 * La oferta elegida no puede sostener una clase: no es GRUPAL, esta de baja o su vigencia no
	 * cubre la fecha pedida (409).
	 *
	 * <p>RN-M28-001. <b>409 y no 404 a proposito</b>, igual que {@link #OFERTA_NO_AGENDABLE}: la
	 * oferta existe y quien programa la esta viendo en la lista. Lleva {@code motivo}, porque "no
	 * es grupal" manda a elegir otra oferta y "no esta vigente" manda a mover la fecha.
	 */
	CLASE_NO_PROGRAMABLE("clase-no-programable"),
	/**
	 * La transicion pedida no existe en la maquina de estados de la clase, o su ventana no la
	 * admite (409). Lleva {@code motivo}.
	 *
	 * <p>Gemelo de {@link #TURNO_TRANSICION_NO_PERMITIDA} y por el mismo criterio: un solo tipo
	 * para "ya esta cancelada" y "ya empezo", porque para la pantalla el desenlace es el mismo.
	 * <b>No se reusa el del turno</b>: una clase no es un turno, y un cliente que mapee el tipo a
	 * una pantalla terminaria refrescando el turno equivocado.
	 */
	CLASE_TRANSICION_NO_PERMITIDA("clase-transicion-no-permitida"),
	/**
	 * La capacidad pedida no es sostenible: supera la de la oferta o la del espacio, o queda por
	 * debajo de los participantes ya confirmados (409). RN-M28-002 y RF-M12-012.
	 *
	 * <p>Lleva {@code capacidadMaxima} y {@code motivo} para que la pantalla pueda corregir el
	 * numero sola en vez de solo mostrar el error. Es la misma idea que {@code maxDays} en
	 * {@link #VENTANA_DEMASIADO_AMPLIA}.
	 */
	CLASE_CAPACIDAD_NO_ADMITIDA("clase-capacidad-no-admitida"),

	// --- Inscripciones a clases (M28, AKINE-08.02) ------------------------------------------
	/**
	 * No queda lugar en la clase y quien inscribe no acepto la lista de espera (409). RF-M28-002.
	 *
	 * <p>Lo pide el plan explicitamente —"error especifico de clase completa"— y tiene tipo propio
	 * porque el desenlace en pantalla no se parece a ningun otro 409: no hay nada que corregir en
	 * el formulario, lo que hay es una alternativa que ofrecer. Por eso lleva
	 * {@code capacidadEfectiva} y {@code ocupados}: con esos dos numeros la pantalla puede ofrecer
	 * la cola sin otra vuelta al servidor.
	 *
	 * <p><b>No se reusa {@link #CLASE_CAPACIDAD_NO_ADMITIDA}</b>, que dice algo distinto: aquel es
	 * "la capacidad que configuraste no es admisible" y este es "la capacidad configurada esta
	 * llena".
	 */
	CLASE_COMPLETA("clase-completa"),
	/**
	 * La transicion pedida no existe en la maquina de estados de la inscripcion, o la persona no
	 * esta en condiciones de ser inscripta (409). RN-M28-004. Lleva {@code motivo}.
	 *
	 * <p><b>No se reusa {@link #CLASE_TRANSICION_NO_PERMITIDA}</b> aunque sean gemelos: un cliente
	 * que mapea el tipo a una pantalla terminaria refrescando la clase entera cuando lo que quedo
	 * viejo es una fila de la lista de participantes. Mismo criterio con el que 08.01 se nego a
	 * reusar el del turno.
	 */
	INSCRIPCION_TRANSICION_NO_PERMITIDA("inscripcion-transicion-no-permitida"),

	// --- Productos de pack y pases (M29, AKINE-08.06) ---------------------------------------

	/**
	 * El producto no se puede vender hoy: esta dado de baja o fuera de su ventana comercial (409).
	 * Lleva {@code motivo}. Es el caso borde "producto inactivo durante el checkout": se revalida
	 * dentro de la transaccion de la venta.
	 */
	PRODUCTO_NO_VENDIBLE("producto-no-vendible"),
	/** Ya hay un producto vigente con ese nombre en la sede (409). */
	PRODUCTO_NOMBRE_EN_USO("producto-nombre-en-uso"),
	/**
	 * La persona ya tiene ese abono, no anulado, en un periodo que se superpone con el pedido (409,
	 * AKINE-08.08): un periodo genera como maximo una obligacion.
	 */
	ABONO_PERIODO_SUPERPUESTO("abono-periodo-superpuesto"),
	/**
	 * El pase no admite el ajuste o la anulacion (409, AKINE-08.07): anulado, vencido, saldo final
	 * fuera de [0, creditos comprados] o, para anular, creditos ya usados. Lleva {@code motivo}.
	 */
	PASE_NO_AJUSTABLE("pase-no-ajustable"),
	/**
	 * La deuda de la venta tiene cobros imputados y el pase no se anula (409, AKINE-08.07): primero
	 * se anula o reintegra el cobro. Lleva {@code obligacionId} y {@code cobrado}.
	 */
	PASE_CON_COBROS("pase-con-cobros"),

	// --- Derivacion al circuito clinico (M28/M09/M10/M11, AKINE-08.04) ----------------------

	/**
	 * La oferta de la clase <b>no genera registro clinico</b>, asi que la participacion no se
	 * deriva (409). RF-M09-007 y CA-M09-007-06.
	 *
	 * <p>Es el <b>gate duro</b> de la etapa y el primero que se evalua: una clase de Yoga, de
	 * Pilates preventivo o de gimnasia no toca la Historia Clinica, no abre historia y no escribe
	 * una fila. Se decide antes de resolver la persona, justamente para que no quede rastro clinico
	 * de una actividad que no lo es.
	 *
	 * <p><b>409 y no 403</b>: no es un problema de permisos. La configuracion de la oferta es la
	 * que no admite la operacion, y quien opera puede verla y cambiarla en M27.
	 */
	OFERTA_NO_CLINICA("oferta-no-clinica"),

	/**
	 * La participacion no tiene asistencia registrada, o la tiene con la persona <b>ausente</b>
	 * (409). AKINE-08.04.
	 *
	 * <p><b>No se deriva a quien no vino.</b> La inscripcion es una reserva; derivarla abriria un
	 * contexto clinico para alguien que quizas nunca aparecio. Si el mostrador marco ausente por
	 * error, el camino es <b>corregir la asistencia</b> —08.03 dejo la correccion con motivo y
	 * evento—, no forzar la derivacion. Lleva {@code resultado} cuando hay asistencia, para que la
	 * pantalla pueda ofrecer la correccion en vez de un mensaje ciego.
	 */
	PARTICIPACION_SIN_ASISTENCIA("participacion-sin-asistencia"),

	/**
	 * La autorizacion declarada al derivar no habilita ese dia (409). RF-M11-008.
	 *
	 * <p><b>409 y no 404</b>: la autorizacion existe, es de ese paciente y es de ese tenant — los
	 * cuatro casos en que no lo es ya colapsaron a {@code not-found} en {@code AutorizacionDirectory},
	 * a proposito. Lo que pasa es que no sirve, y el operador puede hacer algo: pedir otra, o
	 * derivar sin declararla. Lleva {@code motivo} —{@code VENCIDA}, {@code AGOTADA},
	 * {@code AUN_NO_VIGENTE}, {@code NO_APROBADA}— calculado por {@code person} y no reinterpretado.
	 *
	 * <p><b>No se reusa {@link #AUTORIZACION_SIN_SALDO}</b>: aquel es el desenlace de un consumo
	 * que se intento, y derivar <b>no consume nada</b>. Mezclarlos haria que una pantalla creyera
	 * que se descontaron unidades.
	 */
	AUTORIZACION_NO_ELEGIBLE("autorizacion-no-elegible"),

	/**
	 * La derivacion no existe o es de otra organizacion (404).
	 *
	 * <p>Los dos casos colapsan: distinguirlos confirmaria que ese id existe. Cross-tenant es 404,
	 * nunca 403.
	 */
	DERIVACION_NO_ACCESIBLE("derivacion-no-accesible"),

	/**
	 * La atencion no se puede cerrar porque la deuda del paciente es el precio particular y la
	 * oferta no tiene precio vigente ese dia (409). DP-17, AKINE E-7b.
	 *
	 * <p>Toda prestacion cerrada genera deuda. Antes de DP-17 el cierre pasaba y no se devengaba
	 * nada —una prestacion sin deuda, que nadie nota hasta cuadrar la caja—. Lleva
	 * {@code ofertaId}, {@code dia} (fecha local de la sede) y {@code motivo}
	 * ({@code PARTICULAR_POR_RECEPCION}, {@code OFERTA_SIN_OBRA_SOCIAL},
	 * {@code SIN_COBERTURA_APLICABLE}). La sesion sigue abierta y sin numero: se carga el precio en
	 * la oferta y se reintenta el cierre tal cual.
	 */
	OFERTA_SIN_PRECIO("oferta-sin-precio"),

	/**
	 * La atencion individual no se puede cerrar porque su practica no tiene arancel cargado (409).
	 * Reemplaza a {@code oferta-sin-precio} para las individuales desde V83: el turno es de una
	 * practica y el precio particular es el arancel de esa practica.
	 *
	 * <p>Lleva {@code practicaId} (nulo si la atencion no informa practica) y {@code dia} (fecha
	 * local de la sede). La sesion sigue abierta y sin numero: se carga el arancel en Coberturas y
	 * se reintenta el cierre tal cual.
	 */
	PRACTICA_SIN_ARANCEL("practica-sin-arancel"),

	/**
	 * La participacion no tiene ninguna derivacion clinica vigente, o la que se nombro no esta
	 * vigente o no es de esa participacion (409). AKINE-08.05.
	 *
	 * <p><b>Derivar es la puerta y atender es entrar</b>: una Sesion de origen grupal cuelga de
	 * una derivacion vigente (08.04) y de ninguna otra cosa. El remedio es derivar primero.
	 */
	PARTICIPACION_SIN_DERIVACION("participacion-sin-derivacion"),

	/**
	 * La participacion tiene mas de una derivacion vigente —a Casos distintos— y el pedido no dijo
	 * a cual corresponde la atencion (409). AKINE-08.05. Lleva {@code derivacionIds}.
	 *
	 * <p>No se elige por el cliente: elegir el Caso equivocado numera la Sesion dentro de otro
	 * tratamiento, y eso no se corrige sin reescribir historia clinica.
	 */
	DERIVACION_AMBIGUA("derivacion-ambigua"),

	/**
	 * La derivacion no se puede revertir porque ya cuelga de ella una Sesion (409). AKINE-08.05.
	 *
	 * <p>Revertirla dejaria una atencion clinica documentada sin el vinculo que explica de donde
	 * vino el paciente. Es el cerrojo que 08.04 dejo anunciado para cuando existiera la tabla.
	 */
	DERIVACION_CON_SESION("derivacion-con-sesion"),

	/**
	 * Se intento cambiar o quitar el Caso de una Sesion de origen grupal (409). AKINE-08.05.
	 *
	 * <p>El Caso de esa atencion lo fijo la derivacion de la que salio: cambiarlo aca dejaria una
	 * Sesion numerada en un Caso distinto del que la derivacion declara. El camino es atender
	 * desde la derivacion al otro Caso.
	 */
	CASO_DE_ATENCION_GRUPAL("caso-de-atencion-grupal"),

	// --- Honorarios por clase (AKINE-08.09b, DP-38) --------------------------------------

	/**
	 * Ya hay un honorario por clase activo de la oferta cuyo periodo se pisa con el pedido (409).
	 * Lo produce el servicio bajo el lock de la oferta, como el precio particular.
	 */
	HONORARIO_DE_CLASE_SOLAPADO("honorario-de-clase-solapado"),
	/** El honorario por clase esta dado de baja: no admite cambios ni otra baja (409). */
	HONORARIO_DE_CLASE_INACTIVO("honorario-de-clase-inactivo"),
	/**
	 * La clase ya tiene honorarios liquidados vigentes: cambiar sus instructores cambiaria el
	 * reparto de una liquidacion cerrada (409). Se anula el egreso, que la libera, y se reintenta.
	 */
	CLASE_CON_HONORARIOS_LIQUIDADOS("clase-con-honorarios-liquidados"),
	/**
	 * El borrador de honorarios cambio entre que se miro y se confirmo: otra liquidacion, una
	 * asistencia corregida o una tarifa nueva (409). Lleva el borrador actual; se revisa y se
	 * vuelve a confirmar.
	 */
	BORRADOR_DE_HONORARIOS_DESACTUALIZADO("borrador-de-honorarios-desactualizado"),
	/** El borrador de honorarios no tiene ninguna clase liquidable en el periodo (409). */
	LIQUIDACION_DE_HONORARIOS_VACIA("liquidacion-de-honorarios-vacia"),
	/**
	 * El egreso nacio de una liquidacion de honorarios: su importe, categoria y periodo son los de
	 * la liquidacion y no se editan (409). Se anula el egreso y se vuelve a liquidar.
	 */
	EGRESO_DE_LIQUIDACION("egreso-de-liquidacion"),

	// --- Atencion clinica (DP-43: U-09, U-24, U-25) ----------------------------------------

	/**
	 * La oferta de la atencion exige Caso Clinico y no se eligio ninguno (409). RF-M10-007, U-09.
	 *
	 * <p>Lo emite iniciar —de turno o sin turno— sin {@code casoId}, quitar el Caso de una atencion
	 * abierta y cerrar una atencion sin Caso, siempre que la oferta tenga
	 * {@code requiereCasoClinico = true}. <b>409 y no 400</b>: el pedido es el mismo que en una
	 * oferta que no lo exige; lo que lo impide es la configuracion de la oferta, y la accion que
	 * corresponde es elegir (o abrir) un Caso, no corregir el cuerpo. Lleva {@code ofertaId}.
	 */
	CASO_CLINICO_REQUERIDO("caso-clinico-requerido"),

	/**
	 * La sesion se cerro hace mas de lo que la organizacion admite para enmendarla (409). U-25.
	 *
	 * <p>La ventana se cuenta desde el cierre y la fija cada organizacion (30 dias si no la fijo).
	 * Lleva {@code cerradaEn}, {@code ventanaDias} y {@code enmendableHasta}, para que la pantalla
	 * diga desde cuando no se puede, en vez de un "no se puede" sin fecha.
	 */
	ENMIENDA_FUERA_DE_VENTANA("enmienda-fuera-de-ventana"),

	/**
	 * El profesional no esta habilitado para la oferta en este momento (409). U-24.
	 *
	 * <p>Lo emiten la atencion sin turno —que no pasa por el motor de agenda, que es quien
	 * filtraba habilitaciones en la reserva— y el reemplazo del profesional. Una oferta sin
	 * habilitaciones declaradas admite a todos (regla de V28).
	 */
	PROFESIONAL_NO_HABILITADO_EN_OFERTA("profesional-no-habilitado-en-oferta"),

	// --- Biblioteca (M30) -------------------------------------------------------------------

	/** La biblioteca esta apagada por configuracion (409). */
	BIBLIOTECA_DESHABILITADA("biblioteca-deshabilitada"),

	/** El libro no existe o es de otra organizacion (404, nunca 403). */
	LIBRO_NO_ENCONTRADO("libro-no-encontrado"),

	/** Ya hay un libro con el mismo contenido en la organizacion (409). Lleva {@code libroId}. */
	LIBRO_DUPLICADO("libro-duplicado"),

	/** El archivo no se acepta (400). Lleva {@code causa}: NO_ES_PDF, MUY_GRANDE o VACIO. */
	LIBRO_ARCHIVO_NO_ACEPTADO("libro-archivo-no-aceptado"),

	/** El libro se esta procesando y no admite la operacion (409). */
	LIBRO_EN_PROCESO("libro-en-proceso"),

	/** La cola de consultas a la biblioteca esta llena (503, con {@code Retry-After}). */
	CONSULTA_OCUPADA("consulta-ocupada"),

	/**
	 * El modelo de lenguaje no responde o vencio el plazo (503). Lo emiten la consulta a la
	 * biblioteca y el asistente de datos.
	 */
	ASISTENTE_NO_DISPONIBLE("asistente-no-disponible"),

	// --- Asistente de datos (docs/diseno/AKINE-asistente-de-datos.md) -------------------------

	/** El asistente de datos esta apagado por configuracion (409). */
	ASISTENTE_DESHABILITADO("asistente-deshabilitado"),

	/** Las acciones del asistente estan apagadas por configuracion o por el centro (409). */
	ACCIONES_DESHABILITADAS("acciones-deshabilitadas"),

	/** La accion propuesta vencio, se descarto o la esta confirmando otro pedido (409). */
	ACCION_NO_VIGENTE("accion-no-vigente"),

	// --- Dictado por voz (docs/diseno/AKINE-dictado-por-voz.md) -------------------------------

	/** El dictado por voz esta apagado por configuracion (409). */
	DICTADO_DESHABILITADO("dictado-deshabilitado"),

	/** Whisper, o el modelo que reparte el texto en campos, no responde o vencio el plazo (503). */
	DICTADO_NO_DISPONIBLE("dictado-no-disponible"),

	// --- Carga por Telegram (docs/diseno/AKINE-telegram.md) -----------------------------------

	/** La carga por Telegram esta apagada por configuracion (409). */
	TELEGRAM_DESHABILITADO("telegram-deshabilitado"),

	/** El centro no conecto un bot de Telegram (409). */
	TELEGRAM_SIN_BOT("telegram-sin-bot"),

	// --- IA por plan (docs/diseno/AKINE-ia-con-key-propia.md) ---------------------------------------

	/**
	 * El centro no tiene servicio de IA para responder: no la contrato, o falta la clave que le corresponde, o
	 * la clave fallo. Sin respaldo a otro modelo (503). El motivo va al log y a la auditoria, no al usuario.
	 */
	ASISTENTE_SIN_SERVICIO("asistente-sin-servicio"),

	/** La clave de Anthropic solo la carga un centro con IA propia (409). */
	IA_MODALIDAD_NO_PERMITE_CLAVE("ia-modalidad-no-permite-clave"),

	/** La IA integrada del centro llego al cupo mensual en dolares y se detiene hasta el mes siguiente (503). */
	IA_CUPO_AGOTADO("ia-cupo-agotado"),

	/** IA integrada: el centro no tiene ese nivel, no hay nada que operar desde plataforma (409). */
	IA_NO_INCLUIDA("ia-no-incluida"),

	/** La Admin API de Anthropic no esta configurada, la rechaza o no responde (409, 502 o 503). */
	ADMIN_DE_ANTHROPIC("admin-de-anthropic"),

	/** No se pudo hablar con Anthropic para verificar la clave; no se guardo nada (503). */
	CLAVE_NO_VERIFICADA("clave-no-verificada"),

	// --- Sugerencias de evolucion (M31 fase 2) ------------------------------------------------

	/** La misma cuenta ya tiene un pedido de sugerencias en curso en esta instancia (429). */
	GENERACION_EN_CURSO("generacion-en-curso"),

	/** Se lleno el cupo del modelo de sugerencias de esta instancia (503). */
	MODELO_OCUPADO("modelo-ocupado"),

	/** El modelo de sugerencias no respondio, respondio con error o vencio el plazo (503). */
	MODELO_NO_DISPONIBLE("modelo-no-disponible"),

	/** La sugerencia ya tiene respuesta; la primera no se pisa (409). */
	SUGERENCIA_YA_RESPONDIDA("sugerencia-ya-respondida"),

	// =================================================================================
	// Portal del paciente (30/11/2026, docs/diseno/AKINE-portal-del-paciente.md)
	// =================================================================================

	/** 400: al aceptar la invitacion, el documento falta o no coincide con el del padron. */
	PORTAL_DOCUMENTO_NO_COINCIDE("portal-documento-no-coincide"),
	/** 403: la cuenta no tiene un acceso al portal activo, el portal esta apagado o el perfil se dio de baja. */
	PORTAL_SIN_ACCESO("portal-sin-acceso"),
	/** 409: el centro no tiene el portal habilitado. */
	PORTAL_APAGADO("portal-apagado"),
	/** 409: la persona no tiene correo cargado. */
	PORTAL_SIN_EMAIL("portal-sin-email"),
	/** 409: la persona no tiene documento cargado. */
	PORTAL_SIN_DOCUMENTO("portal-sin-documento"),
	/** 409: el correo ya es de un colaborador del centro. */
	PORTAL_YA_ES_COLABORADOR("portal-ya-es-colaborador"),
	/** 409: la persona ya tiene un acceso invitado o activo. */
	PORTAL_ACCESO_EXISTENTE("portal-acceso-existente"),
	/** 409: ya hay una invitacion en bloque en curso en el centro. */
	PORTAL_INVITACION_EN_BLOQUE_EN_CURSO("portal-invitacion-en-bloque-en-curso"),
	/** 409: la oferta no esta habilitada para reservar desde el portal. */
	PORTAL_OFERTA_NO_RESERVABLE("portal-oferta-no-reservable"),
	/** 409: el horario esta antes de la anticipacion minima o despues de la ventana del centro. */
	PORTAL_FUERA_DE_VENTANA("portal-fuera-de-ventana"),
	/** 409: el paciente ya tiene el maximo de turnos futuros reservados desde el portal. */
	PORTAL_TOPE_DE_TURNOS("portal-tope-de-turnos"),
	/** 409: ya paso el plazo para cancelar desde el portal. */
	PORTAL_CANCELACION_FUERA_DE_PLAZO("portal-cancelacion-fuera-de-plazo"),
	/** 409: el plan de tratamiento no tiene sesiones disponibles para ese servicio. */
	PORTAL_PLAN_SIN_SESIONES("portal-plan-sin-sesiones"),
	/** 400: se pidieron a la vez la IA integrada y la IA con key propia; son niveles excluyentes. */
	IA_NIVELES_EXCLUYENTES("ia-niveles-excluyentes"),
	/** 404: la meta del caso no existe, se saco, o es de otro caso u organizacion (V95). */
	META_DEL_CASO_NO_ACCESIBLE("meta-del-caso-no-accesible"),
	/**
	 * 409: el caso ya tiene una meta viva para esa medida y ese lado (V95). Lleva
	 * {@code metaExistenteId}: lo que corresponde es editar esa.
	 */
	META_DEL_CASO_DUPLICADA("meta-del-caso-duplicada"),
	/**
	 * 404: la actividad no existe, se saco, o es de otro caso u organizacion (V96). Tambien la
	 * emite {@code encounter} cuando se carga el valor de una actividad que no es del caso de la
	 * sesion.
	 */
	ACTIVIDAD_DEL_CASO_NO_ACCESIBLE("actividad-del-caso-no-accesible"),
	/** 409: el caso ya tiene 3 actividades vivas (V96). Lleva {@code maximo}. */
	ACTIVIDADES_DEL_CASO_COMPLETAS("actividades-del-caso-completas"),
	/** 409: el caso ya tiene una actividad viva con ese nombre (V96). */
	ACTIVIDAD_DEL_CASO_DUPLICADA("actividad-del-caso-duplicada");

	/** Prefijo unico de los {@code type} del proyecto (ADR-0005). */
	public static final String BASE = "https://akine.app/problems/";

	private final URI uri;

	ProblemType(String slug) {
		this.uri = URI.create(BASE + slug);
	}

	/** La URI absoluta, que es lo que viaja en el cuerpo del Problem Detail. */
	public URI uri() {
		return uri;
	}

	/** La URI como texto, para los caminos que serializan el cuerpo a mano. */
	public String value() {
		return uri.toString();
	}

	/**
	 * El catalogo completo, en el orden en que esta declarado.
	 *
	 * <p>Lo consume {@code OpenApiConfig} para publicar el schema. Devuelve las URIs y no los
	 * slugs porque es lo que el cliente compara contra {@code problem.type}.
	 */
	public static List<String> valores() {
		return Arrays.stream(values()).map(ProblemType::value).toList();
	}
}
