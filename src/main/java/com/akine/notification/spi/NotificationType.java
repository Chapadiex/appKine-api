package com.akine.notification.spi;

/**
 * Tipos de notificacion que el outbox sabe entregar en 01.02.
 *
 * <p>El tipo determina el template (asunto y cuerpo) y si la entrega necesita reconstruir un
 * enlace seguro. Vive en {@code spi} —y no en {@code domain}— porque forma parte del contrato
 * que otros modulos usan al encolar: si viviera en {@code domain}, quien encola tendria que
 * importar el modelo interno de {@code notification} y eso rompe la regla de ownership.
 *
 * <p>En 01.02 solo hay eventos de identidad. Cada etapa posterior agrega los suyos; agregar un
 * valor es aditivo y no rompe a nadie.
 */
public enum NotificationType {

	/** Activacion de una cuenta recien registrada. Necesita enlace seguro. */
	ACTIVACION_CUENTA(true),

	/** Invitacion a colaborar en una organizacion. Necesita enlace seguro. */
	INVITACION_COLABORADOR(true),

	/** Recuperacion de contrasena. Necesita enlace seguro. */
	RECUPERACION_PASSWORD(true),

	/**
	 * Aviso "ya tenes cuenta" que se envia cuando alguien intenta registrarse con un email
	 * existente (challenge D-4: el registro responde 202 uniforme y no revela existencia).
	 * No lleva enlace: solo invita a iniciar sesion o a recuperar la contrasena.
	 */
	CUENTA_YA_REGISTRADA(false),

	/**
	 * La clase en la que alguien estaba inscripto se reprogramo o se cancelo (RF-M26-006,
	 * AKINE-08.02). No lleva enlace: informa un cambio, no habilita una accion.
	 *
	 * <p><b>Un mensaje por destinatario y ninguno nombra a otro participante</b>: CA-M26-006-06
	 * pide notificar "sin exponer la lista completa", y el outbox lo hace cumplir solo porque cada
	 * fila tiene un unico destinatario y su payload pasa por la lista blanca de claves.
	 */
	CLASE_MODIFICADA(false),

	/**
	 * Se libero un lugar y la persona paso de la lista de espera a tenerlo (RF-M26-007,
	 * AKINE-08.02).
	 *
	 * <p><b>El aviso NO es la reserva.</b> Para cuando este mail sale, el lugar ya esta otorgado en
	 * la base: la promocion es automatica y el correo la comunica. Si alguna vez se implementa la
	 * ventana de aceptacion —ofrecer sin reservar—, va a hacer falta un tipo distinto, porque el
	 * texto de este afirma que el lugar es suyo.
	 */
	CUPO_LIBERADO(false),

	/**
	 * Se inscribio a la persona en una clase y el lugar es suyo (26/11/2026). Dice fecha, hora y
	 * sede, y trae el enlace para agendarla en Google Calendar. Como los demas avisos de clase, sin
	 * el titulo (U-46 d). La inscripcion en lista de espera no lo manda: el lugar no es suyo todavia.
	 */
	INSCRIPCION_A_CLASE(false),

	/**
	 * Se reservo un turno a nombre de la persona (RF-M26-002, AKINE E-5). Comunica fecha, hora,
	 * sede y servicio, y nada mas: ni profesional, ni nada clinico (RN-M26-002).
	 */
	TURNO_RESERVADO(false),

	/**
	 * Se cancelo un turno de la persona (RF-M26-003). <b>El motivo de la cancelacion no viaja</b>:
	 * lo escribe el recepcionista en texto libre y puede decir cualquier cosa, incluido algo
	 * clinico. El mail solo dice que turno se cancelo.
	 */
	TURNO_CANCELADO(false),

	/**
	 * Se movio un turno de la persona a otro horario (RF-M26-003). Lleva el horario anterior y el
	 * nuevo; tampoco lleva el motivo, por la misma razon que la cancelacion.
	 */
	TURNO_REPROGRAMADO(false),

	/**
	 * El pase o abono de la persona vence pronto (RF-M26-008, AKINE-08.08). Lleva el producto, la
	 * fecha y el saldo, y si el abono se va a renovar solo. <b>No renueva ni consume nada</b>
	 * (CA-M26-008-06): informa.
	 */
	PASE_POR_VENCER(false),

	/** Al pase o abono de la persona le quedan pocos creditos (RF-M26-008, AKINE-08.08). */
	PASE_SALDO_BAJO(false),

	/**
	 * Al ADMINISTRADOR, no a la persona (DP-40, U-43): se apago sola la renovacion automatica de uno o
	 * mas abonos porque quien la autorizo ya no puede vender en la sede. Dice cuantos, en que sede y
	 * quien la habia autorizado: ningun dato de las personas titulares ni un id.
	 */
	ABONO_RENOVACION_APAGADA(false),

	/**
	 * A la plataforma (18/11/2026): llego un pedido de prueba gratis desde la landing. Dice el
	 * centro, los servicios y las sedes; los datos de contacto se ven en la bandeja.
	 */
	PEDIDO_DE_PRUEBA_RECIBIDO(false),

	/**
	 * A la plataforma (27/11/2026, pago con Mercado Pago): un pago quedo a revisar, fue devuelto o
	 * entro un segundo pago aprobado. Dice el centro, el motivo y el estado; el detalle esta en Pagos.
	 */
	PAGO_A_REVISAR(false),

	/** Al duenio: a su prueba gratis le quedan pocos dias. */
	PRUEBA_POR_VENCER(false),

	/** Al duenio: termino la prueba y el centro quedo en solo lectura. */
	PRUEBA_VENCIDA(false),

	/**
	 * A los administradores del centro (19/11/2026, docs/diseno/AKINE-cobro-mensual.md): el periodo
	 * pagado vence en 15, 10, 5, 2 o 1 dias. Dice cuantos dias quedan y la fecha.
	 */
	SUSCRIPCION_POR_VENCER(false),

	/** Vencio el periodo pagado: quedan 3 dias de gracia y dice cuando pasa a solo lectura. */
	SUSCRIPCION_VENCIDA(false),

	/** Mercado Pago no pudo cobrar el debito automatico del mes (01/12/2026). */
	DEBITO_AUTOMATICO_RECHAZADO(false),

	/** Mercado Pago cancelo el debito automatico (rechazos repetidos u otro motivo). */
	DEBITO_AUTOMATICO_CANCELADO(false),

	/** Paso la gracia: el centro quedo en solo lectura y dice cuando se cierra el acceso. */
	SUSCRIPCION_SUSPENDIDA(false),

	/** Se cerro el acceso por falta de pago. Los datos se conservan. */
	SUSCRIPCION_CERRADA(false),
	/**
	 * Al paciente (08/12/2026): el comprobante de su cobro (factura o nota de credito) con el PDF
	 * adjunto. La factura sale sola al autorizarse, y el centro puede reenviar cualquiera. La fila
	 * lleva en {@code referenciaTokenId} el id del comprobante, no el archivo: lo genera
	 * {@link AdjuntoDeNotificacion} en el momento del envio.
	 */
	COMPROBANTE_FISCAL(false);

	private final boolean requiereEnlaceSeguro;

	NotificationType(boolean requiereEnlaceSeguro) {
		this.requiereEnlaceSeguro = requiereEnlaceSeguro;
	}

	/**
	 * Indica si la entrega necesita que se reconstruya un enlace de un solo uso.
	 *
	 * <p>Cuando es {@code true}, encolar exige una referencia opaca al token
	 * ({@code referenciaTokenId}): el enlace NO viaja en la fila del outbox (T-11).
	 */
	public boolean requiereEnlaceSeguro() {
		return requiereEnlaceSeguro;
	}

	/**
	 * Indica si el correo lleva un archivo que arma {@link AdjuntoDeNotificacion} al enviar. Sin el
	 * archivo el correo no sale: un aviso de factura sin la factura no sirve.
	 */
	public boolean llevaAdjunto() {
		return this == COMPROBANTE_FISCAL;
	}
}
