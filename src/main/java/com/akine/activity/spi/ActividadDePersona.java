package com.akine.activity.spi;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Las clases de una persona vistas por ella misma: inscripciones que vienen, asistencias y pases.
 * Solo lectura, para el portal del paciente. Sin permisos: quien llama ya resolvio que la persona
 * es la del pedido.
 */
public interface ActividadDePersona {

	/** Inscripciones vivas (no canceladas) en clases que todavia no empezaron, la mas cercana primero. */
	List<InscripcionDePersona> inscripcionesVigentes(long organizationId, long personaId, Instant ahora);

	/** Asistencias registradas en clases con inicio en {@code [desde, hasta)}, la mas nueva primero. */
	List<AsistenciaDePersona> asistencias(long organizationId, long personaId, Instant desde, Instant hasta);

	/** Pases activos y los que terminaron en los ultimos 90 dias, el de vencimiento mas lejano primero. */
	List<PaseDePersona> pases(long organizationId, long personaId, LocalDate hoy);

	record InscripcionDePersona(long claseId, String titulo, long consultorioId, Instant inicio, Instant fin,
			String estado, Integer posicionEspera) {
	}

	record AsistenciaDePersona(long claseId, String titulo, Instant inicio, String resultado) {
	}

	record PaseDePersona(long id, String nombre, String tipo, int creditosDisponibles, LocalDate vigenciaHasta,
			String estado, boolean vigente) {
	}
}
