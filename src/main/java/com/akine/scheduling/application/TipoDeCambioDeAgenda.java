package com.akine.scheduling.application;

import java.util.Arrays;
import java.util.Collection;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Los cambios que muestra el historial de agenda de un profesional, cada uno con el {@code event_type}
 * de {@code audit_event} que lo registra. La fuente de verdad es la auditoria transversal: este enum
 * solo le pone nombre de pantalla.
 *
 * <p>Las ausencias, licencias y vacaciones son excepciones de tipo cierre ({@code EXCEPCION_*}), y un
 * desbloqueo es la baja de una excepcion. El cambio de profesional de un turno es una reprogramacion
 * (la vista lo marca con {@code cambioDeProfesional}).
 *
 * <p>{@code CIERRE_DE_SEDE_*} comparten el {@code event_type} con {@code EXCEPCION_*}: son la misma
 * excepcion, pero de la sede entera y sin profesional. Se distinguen por la entidad que el historial
 * resolvio que afecta a la persona, no por el tipo de evento.
 */
public enum TipoDeCambioDeAgenda {

	HORARIO_ALTA("DISPONIBILIDAD_BLOQUE_CREATED", Entidad.HORARIO, "Se agreg\u00f3 un horario"),
	HORARIO_EDICION("DISPONIBILIDAD_BLOQUE_UPDATED", Entidad.HORARIO, "Se cambi\u00f3 un horario"),
	HORARIO_BAJA("DISPONIBILIDAD_BLOQUE_DEACTIVATED", Entidad.HORARIO, "Se quit\u00f3 un horario"),
	EXCEPCION_ALTA("DISPONIBILIDAD_EXCEPCION_CREATED", Entidad.EXCEPCION, "Se carg\u00f3 un cierre o apertura"),
	EXCEPCION_EDICION("DISPONIBILIDAD_EXCEPCION_UPDATED", Entidad.EXCEPCION, "Se cambi\u00f3 un cierre o apertura"),
	EXCEPCION_BAJA("DISPONIBILIDAD_EXCEPCION_DEACTIVATED", Entidad.EXCEPCION, "Se quit\u00f3 un cierre o apertura"),
	CIERRE_DE_SEDE_ALTA("DISPONIBILIDAD_EXCEPCION_CREATED", Entidad.CIERRE_DE_SEDE, "Cierre general de sede"),
	CIERRE_DE_SEDE_EDICION("DISPONIBILIDAD_EXCEPCION_UPDATED", Entidad.CIERRE_DE_SEDE, "Cierre general de sede modificado"),
	CIERRE_DE_SEDE_BAJA("DISPONIBILIDAD_EXCEPCION_DEACTIVATED", Entidad.CIERRE_DE_SEDE, "Cierre general de sede revocado"),
	TURNO_RESERVA("TURNO_RESERVADO", Entidad.TURNO, "Se reserv\u00f3 un turno"),
	TURNO_SOBRETURNO("TURNO_SOBRETURNO", Entidad.TURNO, "Se dio un sobreturno"),
	TURNO_CONFIRMACION("TURNO_CONFIRMADO", Entidad.TURNO, "Se confirm\u00f3 un turno"),
	TURNO_CANCELACION("TURNO_CANCELADO", Entidad.TURNO, "Se cancel\u00f3 un turno"),
	TURNO_AUSENCIA("TURNO_AUSENTE", Entidad.TURNO, "El paciente no vino"),
	TURNO_REPROGRAMACION("TURNO_REPROGRAMADO", Entidad.TURNO, "Se movi\u00f3 un turno de horario"),
	TURNO_TRASLADO("TURNO_TRASLADADO", Entidad.TURNO, "Turno trasladado"),
	TURNO_OBSERVACIONES("TURNO_OBSERVACIONES", Entidad.TURNO, "Se cambiaron las observaciones de un turno");

	/** Sobre que es el cambio. */
	public enum Entidad { HORARIO, EXCEPCION, CIERRE_DE_SEDE, TURNO }

	private final String eventType;
	private final Entidad entidad;
	private final String etiqueta;

	TipoDeCambioDeAgenda(String eventType, Entidad entidad, String etiqueta) {
		this.eventType = eventType;
		this.entidad = entidad;
		this.etiqueta = etiqueta;
	}

	/** El texto con que la pantalla de cambios de agenda muestra este tipo ({@code cambios-de-agenda.ts}). */
	public String etiqueta() {
		return etiqueta;
	}

	public String eventType() {
		return eventType;
	}

	public Entidad entidad() {
		return entidad;
	}

	/**
	 * @param deSede {@code true} si la fila es de una excepcion de la sede entera (sin profesional)
	 */
	static Optional<TipoDeCambioDeAgenda> deEvento(String eventType, boolean deSede) {
		return Arrays.stream(values())
				.filter(tipo -> tipo.eventType.equals(eventType))
				.filter(tipo -> (tipo.entidad == Entidad.CIERRE_DE_SEDE) == deSede)
				.findFirst();
	}

	/**
	 * Los tipos de evento cuya etiqueta en pantalla contiene {@code texto} (sin mayusculas ni
	 * acentos), separados entre agenda propia y cierres de la sede entera, que comparten codigo de
	 * evento. {@code null} si no hay texto o ninguna etiqueta coincide.
	 */
	static com.akine.platform.spi.audit.AuditAgendaFilter.TiposPorTexto tiposPorTexto(String texto) {
		if (!com.akine.platform.spi.listado.TextoDeBusqueda.hay(texto)) {
			return null;
		}
		Set<String> propios = Arrays.stream(values())
				.filter(t -> t.entidad != Entidad.CIERRE_DE_SEDE)
				.filter(t -> com.akine.platform.spi.listado.TextoDeBusqueda.contiene(t.etiqueta, texto))
				.map(TipoDeCambioDeAgenda::eventType).collect(Collectors.toSet());
		Set<String> deCierre = Arrays.stream(values())
				.filter(t -> t.entidad == Entidad.CIERRE_DE_SEDE)
				.filter(t -> com.akine.platform.spi.listado.TextoDeBusqueda.contiene(t.etiqueta, texto))
				.map(TipoDeCambioDeAgenda::eventType).collect(Collectors.toSet());
		return propios.isEmpty() && deCierre.isEmpty()
				? null
				: new com.akine.platform.spi.audit.AuditAgendaFilter.TiposPorTexto(propios, deCierre);
	}

	/** Los eventos de la agenda PROPIA del profesional. Vacio o {@code null} = todos. */
	static Set<String> eventTypes(Collection<TipoDeCambioDeAgenda> tipos) {
		return elegidos(tipos).stream().filter(tipo -> tipo.entidad != Entidad.CIERRE_DE_SEDE)
				.map(TipoDeCambioDeAgenda::eventType).collect(Collectors.toSet());
	}

	/** Los eventos de los cierres de sede pedidos. Vacio o {@code null} = los tres. */
	static Set<String> eventTypesDeCierreDeSede(Collection<TipoDeCambioDeAgenda> tipos) {
		return elegidos(tipos).stream().filter(tipo -> tipo.entidad == Entidad.CIERRE_DE_SEDE)
				.map(TipoDeCambioDeAgenda::eventType).collect(Collectors.toSet());
	}

	private static Collection<TipoDeCambioDeAgenda> elegidos(Collection<TipoDeCambioDeAgenda> tipos) {
		return tipos == null || tipos.isEmpty() ? Arrays.asList(values()) : tipos;
	}

	/**
	 * Lee un valor del parametro {@code tipo}, sin distinguir mayusculas.
	 *
	 * @throws IllegalArgumentException si no es uno del enum (400)
	 */
	public static TipoDeCambioDeAgenda leer(String valor) {
		try {
			return valueOf(valor.strip().toUpperCase(Locale.ROOT));
		} catch (RuntimeException invalido) {
			throw new IllegalArgumentException("El tipo de cambio no existe. Valores: "
					+ Arrays.toString(values()));
		}
	}
}
