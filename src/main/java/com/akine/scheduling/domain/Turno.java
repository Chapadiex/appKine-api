package com.akine.scheduling.domain;

import com.akine.scheduling.domain.exception.TransicionDeTurnoNoPermitidaException;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;

/**
 * Una reserva de un slot. <b>No es la prestacion.</b>
 *
 * <p>DP-05: Turno, Recepcion y Sesion son tres maquinas de estado independientes, y ninguna
 * transicion administrativa prueba por si sola que la atencion ocurrio. Por eso esta clase no
 * tiene ningun campo clinico y su estado nunca llega a "atendido".
 *
 * <h2>Guarda su propio intervalo, y no lo deriva de la oferta</h2>
 *
 * <p>{@code inicio} y {@code fin} se congelan al reservar. La duracion de una oferta se puede
 * editar despues —M27 lo permite— y un turno ya tomado no cambia de horario porque alguien
 * corrigio el catalogo. Es el mismo criterio que M18 va a aplicar al importe.
 *
 * <h2>El espacio se clava aca y no en la busqueda</h2>
 *
 * <p>El motor de slots de 05.01 solo verifica que exista algun espacio habilitado; elegir cual es
 * de esta etapa y ocurre dentro de la transaccion que crea el turno, bajo el lock de la sede. Fuera
 * de esa transaccion seria una promesa que dos busquedas concurrentes rompen: las dos verian el
 * mismo box libre.
 */
@Entity
@Table(name = "turno")
public class Turno {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "organization_id", nullable = false, updatable = false)
	private Long organizationId;

	@Column(name = "consultorio_id", nullable = false, updatable = false)
	private Long consultorioId;

	@Column(name = "oferta_id", nullable = false)
	private Long ofertaId;

	/** La practica que se cobra (V83). Copiada de la oferta al reservar; {@code null} en una clase. */
	@Column(name = "practica_id")
	private Long practicaId;

	@Column(name = "persona_id", nullable = false, updatable = false)
	private Long personaId;

	@Column(name = "profesional_membership_id")
	private Long profesionalMembershipId;

	@Column(name = "espacio_id")
	private Long espacioId;

	/**
	 * Serie que genero este turno (AKINE E-3). {@code null} en un turno suelto. Se fija antes del
	 * INSERT y no cambia: la serie es la regla que lo genero, no un dato que se reasigna.
	 */
	@Column(name = "serie_id", updatable = false)
	private Long serieId;

	/**
	 * Cobertura del paciente elegida al reservar (AKINE-05.02). Preferencia, no veredicto: la
	 * recepcion la usa por defecto al validar y la observa si ese dia no aplica. {@code null} =
	 * sin elegir. Se fija antes del INSERT y no cambia: reprogramar mueve este mismo turno.
	 */
	@Column(name = "cobertura_id", updatable = false)
	private Long coberturaId;

	/**
	 * Caso clinico para el que se reservo (flujo unico de turnos, V125). {@code null} en una primera
	 * consulta o un turno suelto: la reserva no le exige a nadie informacion clinica que todavia no
	 * existe (TURNO.md §11). Reprogramar lo conserva: es el mismo turno.
	 */
	@Column(name = "caso_id")
	private Long casoId;

	/** Plan de tratamiento para el que se reservo, o {@code null} (TURNO - Tecnico §72). */
	@Column(name = "plan_id")
	private Long planId;

	/** Desde donde se inicio la reserva. Solo trazabilidad: ver {@link OrigenDeTurno}. */
	@Enumerated(EnumType.STRING)
	@Column(name = "origen", length = 16, updatable = false)
	private OrigenDeTurno origen;

	/**
	 * {@code true} si se reservo sobre un horario ocupado, con autorizacion (TURNO.md §21). Mover el
	 * turno a un horario libre lo deja de ser: el evento de la reprogramacion conserva la historia.
	 */
	@Column(name = "sobreturno", nullable = false)
	private boolean sobreturno;

	@Column(name = "sobreturno_motivo", length = 300)
	private String sobreturnoMotivo;

	@Column(name = "sobreturno_autorizado_por_cuenta_id")
	private Long sobreturnoAutorizadoPorCuentaId;

	/**
	 * Observaciones administrativas del turno (V131): "trae estudios", "viene acompanado". <b>Nunca
	 * clinicas</b>: lo clinico es de la Sesion y de la HC (DP-05). Reprogramar las conserva.
	 */
	@Column(name = "observaciones", length = 500)
	private String observaciones;

	/**
	 * El turno del que nace este por un cambio de sede (V131). {@code null} en todo turno que no es un
	 * traslado. Reprogramar mueve el mismo turno; la sede no se puede mover, y ese unico caso cancela
	 * el original y reserva este apuntando a el.
	 */
	@Column(name = "turno_origen_id", updatable = false)
	private Long turnoOrigenId;

	@Column(name = "inicio", nullable = false)
	private Instant inicio;

	@Column(name = "fin", nullable = false)
	private Instant fin;

	@Enumerated(EnumType.STRING)
	@Column(name = "estado", nullable = false, length = 16)
	private EstadoTurno estado;

	@Column(name = "idempotency_key", length = 80, updatable = false)
	private String idempotencyKey;

	@Column(name = "request_hash", length = 64, updatable = false)
	private String requestHash;

	@Column(name = "reservado_por_cuenta_id", nullable = false, updatable = false)
	private Long reservadoPorCuentaId;

	@Column(name = "reservado_en", nullable = false, updatable = false)
	private Instant reservadoEn;

	@Column(name = "confirmado_en")
	private Instant confirmadoEn;

	@Column(name = "motivo_cancelacion", length = 300)
	private String motivoCancelacion;

	@Column(name = "cancelado_en")
	private Instant canceladoEn;

	@Column(name = "cancelado_por_cuenta_id")
	private Long canceladoPorCuentaId;

	/** A quien se le atribuye la cancelacion. {@code null} en las anteriores a V125. */
	@Enumerated(EnumType.STRING)
	@Column(name = "origen_cancelacion", length = 16)
	private OrigenDeCancelacion origenCancelacion;

	@Column(name = "ausente_en")
	private Instant ausenteEn;

	/**
	 * Si esta ausencia consume una sesion del plan (TURNO.md §19). {@code null} si no se decidio o el
	 * turno no tiene plan, y cuenta como que no consume.
	 */
	@Column(name = "ausencia_consume_sesion")
	private Boolean ausenciaConsumeSesion;

	@Column(name = "reprogramado_en")
	private Instant reprogramadoEn;

	@Column(name = "deleted_at")
	private Instant deletedAt;

	@Version
	@Column(name = "version", nullable = false)
	private long version;

	protected Turno() {
		// Requerido por JPA.
	}

	public Turno(
			long organizationId,
			long consultorioId,
			long ofertaId,
			long personaId,
			Long profesionalMembershipId,
			Long espacioId,
			Instant inicio,
			Instant fin,
			long reservadoPorCuentaId,
			Instant reservadoEn,
			String idempotencyKey,
			String requestHash) {

		if (!fin.isAfter(inicio)) {
			throw new IllegalArgumentException(
					"Un turno termina despues de empezar: " + inicio + " -> " + fin);
		}
		// El CHECK de V30 dice lo mismo del lado de la base. Se valida en las dos puntas a
		// proposito: la base impide la fila corrupta aunque alguien inserte por fuera de JPA, y
		// esta validacion da un mensaje que nombra el problema en vez de un error de constraint.
		if ((idempotencyKey == null) != (requestHash == null)) {
			throw new IllegalArgumentException(
					"La clave de idempotencia y el hash del pedido viajan juntos o no viajan");
		}

		this.organizationId = organizationId;
		this.consultorioId = consultorioId;
		this.ofertaId = ofertaId;
		this.personaId = personaId;
		this.profesionalMembershipId = profesionalMembershipId;
		this.espacioId = espacioId;
		this.inicio = inicio;
		this.fin = fin;
		this.estado = EstadoTurno.RESERVADO;
		this.reservadoPorCuentaId = reservadoPorCuentaId;
		this.reservadoEn = reservadoEn;
		this.idempotencyKey = idempotencyKey;
		this.requestHash = requestHash;
	}

	/**
	 * Confirma la reserva.
	 *
	 * <p><b>Idempotente</b>: confirmar un turno ya confirmado no es un error y no mueve la fecha.
	 * El doble click es el caso normal, no la excepcion, y castigarlo con un 409 obligaria a la
	 * pantalla a distinguir dos situaciones que para el usuario son la misma.
	 */
	public void confirmar(Instant occurredAt) {
		if (estado == EstadoTurno.CONFIRMADO) {
			return;
		}
		// Sin este control un turno cancelado volvia a CONFIRMADO con su baja logica todavia puesta:
		// figuraba confirmado y no ocupaba el lugar.
		exigirEstadoTransitable("ya esta " + estado.name().toLowerCase());
		this.estado = EstadoTurno.CONFIRMADO;
		this.confirmadoEn = occurredAt;
	}

	/**
	 * Cancela la reserva con motivo declarado. <b>Libera el lugar y conserva la fila.</b>
	 *
	 * <p>RN-M12-002 y DP-04: cancelar no elimina fisicamente, exige motivo y queda auditado. La
	 * baja logica es lo que libera el lugar —las consultas de solapamiento filtran por
	 * {@code deletedAt IS NULL}— asi que el hueco vuelve a estar disponible sin borrar nada.
	 *
	 * <p><b>No es idempotente, a diferencia de {@link #confirmar}.</b> Cancelar dos veces no es un
	 * doble click sin consecuencias: entre las dos llamadas el lugar pudo haber sido tomado por
	 * otro paciente, y devolver 200 en silencio le haria creer al operador que la segunda
	 * cancelacion —quiza con otro motivo— quedo registrada.
	 *
	 * @throws TransicionDeTurnoNoPermitidaException si el turno ya termino su ciclo o ya empezo
	 */
	public void cancelar(String motivo, long cuentaId, Instant occurredAt) {
		cancelar(motivo, null, cuentaId, occurredAt);
	}

	/** {@link #cancelar(String, long, Instant)} declarando a quien se le atribuye. */
	public void cancelar(String motivo, OrigenDeCancelacion origen, long cuentaId, Instant occurredAt) {
		// Un paciente que ya hizo el check-in y al que el centro no va a poder atender se cancela SIN
		// anular antes su recepcion (desde E-4 la cancelacion la CIERRA conservando la llegada,
		// ver CicloDeTurnoService). El control de "ya empezo" de mas abajo sigue
		// protegiendo el pasado igual.
		if (!estado.admiteCancelacion()) {
			throw new TransicionDeTurnoNoPermitidaException(
					id, "ya esta " + estado.name().toLowerCase());
		}
		if (!inicio.isAfter(occurredAt)) {
			// DP-04: los turnos pasados o ya ejecutados permanecen inalterables. Un turno que ya
			// paso y no ocurrio no se cancela: se marca AUSENTE, que es un hecho distinto.
			throw new TransicionDeTurnoNoPermitidaException(
					id, "ya empezo; un turno pasado se marca ausente, no se cancela");
		}
		if (motivo == null || motivo.isBlank()) {
			throw new IllegalArgumentException("El motivo de cancelacion es obligatorio (DP-04)");
		}
		this.estado = EstadoTurno.CANCELADO;
		this.origenCancelacion = origen;
		this.motivoCancelacion = motivo.strip();
		this.canceladoEn = occurredAt;
		this.canceladoPorCuentaId = cuentaId;
		this.deletedAt = occurredAt;
	}

	/**
	 * Registra que el paciente no vino. <b>No libera el lugar</b> y no borra nada.
	 *
	 * <p>DP-04, que deroga explicitamente el comportamiento del documento historico de 2019: una
	 * ausencia <b>nunca</b> elimina el turno y nunca altera los siguientes. El lugar sigue ocupado
	 * porque la hora se consumio igual —el profesional estuvo ahi— y liberarlo haria que la agenda
	 * del pasado mintiera sobre lo que ocurrio.
	 *
	 * @throws TransicionDeTurnoNoPermitidaException si el turno todavia no empezo o ya cerro
	 */
	public void marcarAusente(Instant occurredAt) {
		marcarAusente(null, occurredAt);
	}

	/** {@link #marcarAusente(Instant)} decidiendo si consume una sesion del plan. */
	public void marcarAusente(Boolean consumeSesion, Instant occurredAt) {
		exigirEstadoTransitable("ya esta " + estado.name().toLowerCase());
		if (inicio.isAfter(occurredAt)) {
			throw new TransicionDeTurnoNoPermitidaException(
					id, "todavia no empezo; una ausencia solo se registra despues de la hora");
		}
		this.estado = EstadoTurno.AUSENTE;
		this.ausenteEn = occurredAt;
		this.ausenciaConsumeSesion = planId == null ? null : consumeSesion;
	}

	/**
	 * Mueve la reserva a otro intervalo. <b>Es el mismo turno</b>: conserva id, persona e historial.
	 *
	 * <p>DP-04 exige que cada Turno conserve identidad e historial propios, y ademas la Sesion de
	 * M14 cuelga de {@code turno_id} con un unique: un reemplazo por par cancelado/nuevo cortaria
	 * esa cadena. La trazabilidad la da {@code turno_evento}, que guarda el intervalo anterior.
	 *
	 * <p><b>Vuelve a {@code RESERVADO} aunque estuviera confirmado</b>, y no es un descuido: lo que
	 * el paciente confirmo fue OTRO horario. Dejarlo confirmado convertiria la confirmacion en una
	 * marca sin significado.
	 *
	 * @throws TransicionDeTurnoNoPermitidaException si el turno ya cerro su ciclo o ya empezo
	 */
	public void reprogramar(
			Instant nuevoInicio,
			Instant nuevoFin,
			Long nuevoProfesionalId,
			Long nuevoEspacioId,
			Instant occurredAt) {

		exigirEstadoTransitable("ya esta " + estado.name().toLowerCase());
		if (!inicio.isAfter(occurredAt)) {
			throw new TransicionDeTurnoNoPermitidaException(id, "ya empezo y no se puede mover");
		}
		if (!nuevoInicio.isAfter(occurredAt)) {
			throw new TransicionDeTurnoNoPermitidaException(id, "el horario nuevo esta en el pasado");
		}
		if (!nuevoFin.isAfter(nuevoInicio)) {
			throw new IllegalArgumentException(
					"Un turno termina despues de empezar: " + nuevoInicio + " -> " + nuevoFin);
		}
		this.inicio = nuevoInicio;
		this.fin = nuevoFin;
		this.profesionalMembershipId = nuevoProfesionalId;
		this.espacioId = nuevoEspacioId;
		this.estado = EstadoTurno.RESERVADO;
		this.confirmadoEn = null;
		this.reprogramadoEn = occurredAt;
		this.sobreturno = false;
		this.sobreturnoMotivo = null;
		this.sobreturnoAutorizadoPorCuentaId = null;
	}

	/**
	 * Exige que el turno admita registrar la llegada del paciente en su recepcion (M13).
	 *
	 * <p>Desde E-4 (DP-16) la llegada no cambia el turno: es una fila de {@link Recepcion}. Lo que
	 * el turno sigue decidiendo es si hay a que llegar.
	 *
	 * @throws TransicionDeTurnoNoPermitidaException si el turno esta cancelado o ya marcado ausente
	 */
	public void exigirAdmiteLlegada() {
		if (!estado.admiteLlegada()) {
			throw new TransicionDeTurnoNoPermitidaException(
					id, "esta " + estado.name().toLowerCase() + " y no admite registrar una llegada");
		}
	}

	private void exigirEstadoTransitable(String motivo) {
		if (!estado.admiteTransicion()) {
			throw new TransicionDeTurnoNoPermitidaException(id, motivo);
		}
	}

	/** Un turno vivo ocupa lugar. Un cancelado no: su baja logica es lo que libera el hueco. */
	/** Vincula el turno a la serie que lo genera. Solo antes de persistirlo, y una sola vez. */
	public void vincularASerie(long serieId) {
		if (id != null || this.serieId != null) {
			throw new IllegalStateException("La serie de un turno se fija al crearlo y no cambia");
		}
		this.serieId = serieId;
	}

	/** Fija la practica que se cobra, copiada de la oferta. Solo antes de persistir el turno. */
	public void fijarPractica(Long practicaId) {
		if (id != null) {
			throw new IllegalStateException("La practica de un turno se fija al reservarlo; despues se cambia con cambiarPractica");
		}
		this.practicaId = practicaId;
	}

	/**
	 * Cambia la practica del turno (recepcion, antes del cierre de la atencion). La oferta y la practica
	 * cambian juntas: la oferta es la practica de la sede, y el turno no puede quedar con una y la otra.
	 */
	public void cambiarPractica(long ofertaId, long practicaId) {
		exigirEstadoTransitable("ya esta " + estado.name().toLowerCase());
		this.ofertaId = ofertaId;
		this.practicaId = practicaId;
	}

	/** Fija la cobertura elegida al reservar. Solo antes de persistir el turno, y una sola vez. */
	public void elegirCobertura(long coberturaId) {
		if (id != null || this.coberturaId != null) {
			throw new IllegalStateException("La cobertura elegida de un turno se fija al reservarlo");
		}
		this.coberturaId = coberturaId;
	}

	/** Fija desde donde se reservo. Solo antes de persistir el turno. */
	public void declararOrigen(OrigenDeTurno origen) {
		if (id != null) {
			throw new IllegalStateException("El origen de un turno se fija al reservarlo");
		}
		this.origen = origen;
	}

	/**
	 * Asocia el turno a un caso y a un plan, o los quita. Es un dato de la reserva y no de la agenda:
	 * no ocupa nada, asi que no toma el lock de la sede.
	 */
	public void asociarContexto(Long casoId, Long planId) {
		if (estado.esTerminal()) {
			throw new TransicionDeTurnoNoPermitidaException(
					id, "ya esta " + estado.name().toLowerCase() + " y no admite cambios");
		}
		this.casoId = casoId;
		this.planId = planId;
	}

	/** Marca el turno como sobreturno autorizado. Solo antes de persistirlo. */
	public void autorizarSobreturno(String motivo, long cuentaId) {
		if (id != null) {
			throw new IllegalStateException("Un sobreturno se declara al reservarlo");
		}
		if (motivo == null || motivo.isBlank()) {
			throw new IllegalArgumentException("El motivo del sobreturno es obligatorio");
		}
		this.sobreturno = true;
		this.sobreturnoMotivo = motivo.strip();
		this.sobreturnoAutorizadoPorCuentaId = cuentaId;
	}

	/** Largo maximo de las observaciones, el de la columna de V131. */
	public static final int LARGO_DE_OBSERVACIONES = 500;

	/**
	 * Fija o cambia las observaciones. Vacio las borra. No toca la agenda: no ocupa ni libera nada.
	 *
	 * @throws TransicionDeTurnoNoPermitidaException si el turno ya cerro su ciclo
	 */
	public void anotarObservaciones(String texto) {
		if (id != null && estado.esTerminal()) {
			throw new TransicionDeTurnoNoPermitidaException(
					id, "ya esta " + estado.name().toLowerCase() + " y no admite cambios");
		}
		String limpio = texto == null || texto.isBlank() ? null : texto.strip();
		if (limpio != null && limpio.length() > LARGO_DE_OBSERVACIONES) {
			throw new IllegalArgumentException(
					"Las observaciones no pueden superar los " + LARGO_DE_OBSERVACIONES + " caracteres");
		}
		this.observaciones = limpio;
	}

	/** Declara de que turno nace este por un cambio de sede. Solo antes de persistirlo, y una vez. */
	public void trasladadoDesde(long turnoOrigenId) {
		if (id != null || this.turnoOrigenId != null) {
			throw new IllegalStateException("El turno de origen se fija al reservar el traslado");
		}
		this.turnoOrigenId = turnoOrigenId;
	}

	public String getObservaciones() {
		return observaciones;
	}

	public Long getTurnoOrigenId() {
		return turnoOrigenId;
	}

	public boolean estaVivo() {
		return deletedAt == null;
	}

	/** {@code true} si este turno se cruza con {@code [desde, fin)}. Extremos superiores exclusivos. */
	public boolean seCruzaCon(Instant desde, Instant hasta) {
		return inicio.isBefore(hasta) && desde.isBefore(fin);
	}

	public Long getId() {
		return id;
	}

	public Long getOrganizationId() {
		return organizationId;
	}

	public Long getConsultorioId() {
		return consultorioId;
	}

	public Long getOfertaId() {
		return ofertaId;
	}

	public Long getPracticaId() {
		return practicaId;
	}

	public Long getPersonaId() {
		return personaId;
	}

	public Long getSerieId() {
		return serieId;
	}

	public Long getCoberturaId() {
		return coberturaId;
	}

	public Long getCasoId() {
		return casoId;
	}

	public Long getPlanId() {
		return planId;
	}

	public OrigenDeTurno getOrigen() {
		return origen;
	}

	public boolean isSobreturno() {
		return sobreturno;
	}

	public String getSobreturnoMotivo() {
		return sobreturnoMotivo;
	}

	public OrigenDeCancelacion getOrigenCancelacion() {
		return origenCancelacion;
	}

	public Boolean getAusenciaConsumeSesion() {
		return ausenciaConsumeSesion;
	}

	public Long getProfesionalMembershipId() {
		return profesionalMembershipId;
	}

	public Long getEspacioId() {
		return espacioId;
	}

	public Instant getInicio() {
		return inicio;
	}

	public Instant getFin() {
		return fin;
	}

	public EstadoTurno getEstado() {
		return estado;
	}

	public String getIdempotencyKey() {
		return idempotencyKey;
	}

	public String getRequestHash() {
		return requestHash;
	}

	public Long getReservadoPorCuentaId() {
		return reservadoPorCuentaId;
	}

	public Instant getReservadoEn() {
		return reservadoEn;
	}

	public Instant getConfirmadoEn() {
		return confirmadoEn;
	}

	public String getMotivoCancelacion() {
		return motivoCancelacion;
	}

	public Instant getCanceladoEn() {
		return canceladoEn;
	}

	public Long getCanceladoPorCuentaId() {
		return canceladoPorCuentaId;
	}

	public Instant getAusenteEn() {
		return ausenteEn;
	}

	public Instant getReprogramadoEn() {
		return reprogramadoEn;
	}

	public Instant getDeletedAt() {
		return deletedAt;
	}

	public long getVersion() {
		return version;
	}
}
