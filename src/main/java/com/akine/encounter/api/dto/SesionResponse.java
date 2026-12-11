package com.akine.encounter.api.dto;

import com.akine.encounter.application.SesionView;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Una atencion abierta. <b>No es un turno</b>: DP-05 los separa en maquinas de estado distintas. */
@Schema(name = "Sesion", description = "Atencion real, con su borrador y su version de autosave")
public record SesionResponse(

		@Schema(example = "501")
		long id,

		@Schema(example = "7")
		long consultorioId,

		@Schema(
				description = "Historia Clinica del paciente, de la ORGANIZACION y no de la sede "
						+ "(DP-03). Se crea al iniciar la primera atencion si no existia.",
				example = "88")
		long historiaClinicaId,

		@Schema(
				description = "Caso Clinico al que pertenece la atencion (04.03). **Ausente es "
						+ "legitimo** en las ofertas que no lo exigen. Desde DP-43 (RF-M10-007) "
						+ "una oferta con `requiereCasoClinico` no inicia, no quita el caso ni "
						+ "cierra sin el (409 `caso-clinico-requerido`). Las sesiones anteriores "
						+ "sin caso siguen como estaban.",
				example = "17")
		Long casoId,

		@Schema(description = "Turno que origino la atencion. Ausente en una atencion sin turno.", example = "301")
		Long turnoId,

		@Schema(example = "42")
		long ofertaId,

		@Schema(description = "Membership del profesional que atiende. Decide quien puede guardar. "
				+ "Solo cambia por el reemplazo autorizado (DP-43).", example = "31")
		long profesionalId,

		@Schema(
				description = "Estado de la ATENCION, no del turno ni del cobro. `BORRADOR` mientras "
						+ "se carga; `CERRADA` desde el cierre clinico, y sigue `CERRADA` despues de "
						+ "cada enmienda.",
				allowableValues = {"BORRADOR", "CERRADA"},
				example = "BORRADOR")
		String estado,

		@Schema(example = "2026-09-15T12:02:44Z")
		Instant iniciadaEn,

		@Schema(description = "Contenido opaco tal como se guardo. Ausente si todavia no se guardo nada.")
		String borrador,

		@Schema(example = "2026-09-15T12:18:03Z")
		Instant borradorGuardadoEn,

		@Schema(description = "**Devolvela al guardar.** Es lo que impide que dos pestanas se pisen.", example = "3")
		long version,

		@Schema(description = "Evaluacion base cargada. Todos sus campos pueden estar ausentes.")
		EvaluacionResponse evaluacion,

		@Schema(example = "2026-09-15T12:21:00Z")
		Instant evaluadaEn,

		@Schema(
				description = "Evaluacion de la sesion ANTERIOR del mismo paciente. Ausente si es "
						+ "la primera o si ninguna anterior llego a evaluarse. Viaja con la sesion "
						+ "y no en un endpoint aparte porque la pantalla la necesita en el mismo "
						+ "momento: mostrar \"la vez pasada tenia 7\" al lado del campo de dolor es "
						+ "lo que hace que se cargue una evolucion real y no la que se recuerda.")
		PreviaResponse previa,

		@Schema(
				description = "Correlativo por historia clinica: \"la sesion numero 8 de este paciente\". "
						+ "**Ausente mientras la sesion este abierta**, y es lo que la marca como cerrada.",
				example = "8")
		Integer numeroSesion,

		@Schema(
				description = "Correlativo **dentro del Caso Clinico** (regla maestra 3, 04.03). "
						+ "Ausente si la sesion no tiene caso o sigue abierta. **No es "
						+ "numeroSesion**: aquel cuenta dentro de la historia y este dentro del "
						+ "caso. Desde 04.03 \"la sesion 8\" es ambigua si no se dice de que, y "
						+ "ninguna pantalla puede mostrar uno solo sin decir cual es.",
				example = "3")
		Integer numeroEnCaso,

		@Schema(description = "Cierre clinico. Ausente si la sesion sigue abierta.")
		CierreResponse cierre,

		@Schema(example = "2026-09-15T12:48:00Z")
		Instant cerradaEn,

		@Schema(
				description = "Numero de la ultima version de contenido (AKINE-06.06). `0` mientras "
						+ "la sesion esta abierta, `1` desde el cierre, y uno mas por cada enmienda. "
						+ "**No es `version`**, que es el control optimista del autosave.",
				example = "2")
		int ultimoNumeroVersion,

		@Schema(
				description = "`true` si la sesion se corrigio al menos una vez. Viaja calculado y "
						+ "no como comparacion que la pantalla tenga que hacer: que un registro "
						+ "clinico este corregido es un hecho que quien lo lee tiene derecho a ver "
						+ "sin pedir el historial.",
				example = "true")
		boolean fueEnmendada,

		@Schema(
				description = "AKINE-08.05. Derivacion clinica de la que salio una atencion de "
						+ "**origen grupal** (participante de una clase clinica). Ausente en una "
						+ "atencion de turno o sin turno. Si viene, el caso no se puede cambiar "
						+ "(409 `caso-de-atencion-grupal`).",
				example = "88")
		Long derivacionId,

		@Schema(
				description = "AKINE-08.05. Clase programada de la que salio una atencion de origen "
						+ "grupal. Ausente en las demas.",
				example = "640")
		Long claseId,

		@Schema(
				description = "AKINE-08.05. Como se llama la clase de una atencion de origen grupal: "
						+ "su titulo, o el nombre comercial de la oferta si la clase no tiene "
						+ "titulo (el mismo criterio de la semana de clases). Calculado al leer. "
						+ "Ausente si la atencion no es grupal.",
				example = "Pilates terapeutico")
		String claseTitulo,

		@Schema(
				description = "DP-43. Por que se atendio **sin turno**. Viene solo en la atencion "
						+ "sin turno ni derivacion, donde es obligatorio.",
				example = "Paciente con dolor agudo que espero sin turno")
		String motivoSinTurno,

		@Schema(
				description = "U-25 (DP-43). Hasta cuando se puede enmendar la sesion cerrada: el "
						+ "cierre mas la ventana de la organizacion (30 dias si no fijo otra). "
						+ "Despues, la enmienda responde 409 `enmienda-fuera-de-ventana`. Ausente "
						+ "mientras la sesion esta abierta.",
				example = "2026-10-15T12:48:00Z")
		Instant enmendableHasta,

		@ArraySchema(
				arraySchema = @Schema(
						description = "Contrato 0.240.0. Lo que el profesional tiene que saber al "
								+ "iniciar la atencion. **Solo lo llena `iniciarSesion`** (tambien en "
								+ "el inicio idempotente); en las demas respuestas viaja vacio. "
								+ "**Nunca bloquea**: la atencion ya esta abierta."),
				schema = @Schema(implementation = AvisoDeAtencionResponse.class))
		List<AvisoDeAtencionResponse> avisos) {

	@Schema(name = "AvisoDeAtencion", description = "Aviso al iniciar la atencion. No bloquea.")
	public record AvisoDeAtencionResponse(
			@Schema(
					description = "`FALTA_COBRAR_PREPAGO`: el centro cobra antes de atender (cobro "
							+ "previo en AVISO u OBLIGATORIO) y para este turno no hay anticipo. "
							+ "Con el cobro previo apagado no se avisa.",
					allowableValues = {"FALTA_COBRAR_PREPAGO"},
					example = "FALTA_COBRAR_PREPAGO")
			String codigo,
			@Schema(description = "Texto listo para mostrar.",
					example = "Falta cobrar el coseguro (1500.00 ARS): el centro cobra antes de atender. "
							+ "La atencion sigue; el cobro se registra en recepcion.")
			String mensaje,
			@Schema(description = "Lo que falta cobrar, si se pudo cotizar. Ausente si no.", example = "1500.00")
			BigDecimal importe,
			@Schema(description = "Moneda del importe (ISO 4217).", example = "ARS")
			String moneda,
			@Schema(description = "Que se cobra, si se conoce.", allowableValues = {"PARTICULAR", "COSEGURO"},
					example = "COSEGURO")
			String concepto) {
	}

	@Schema(name = "CierreDeSesion", description = "Resultado y proxima conducta")
	public record CierreResponse(
			@Schema(allowableValues = {"PRESENTE", "AUSENTE"}) String asistencia,
			@Schema(description = "Lo unico que registra que se hizo mientras 06.04 no exista") String notaDeCierre,
			String respuestaTratamiento,
			@Schema(allowableValues = {"BUENA", "REGULAR", "MALA"}) String tolerancia,
			String indicaciones,
			@Schema(allowableValues = {"CONTINUA", "ALTA", "DERIVA", "REEVALUA"}) String proximaConducta) {
	}

	@Schema(name = "EvaluacionBase", description = "Dolor, funcion y objetivo de la atencion")
	public record EvaluacionResponse(
			@Schema(allowableValues = {"RAPIDA", "COMPLETA"}) String modo,
			@Schema(description = "No es un diagnostico") String motivoClinico,
			@Schema(description = "Escala 0 a 10", example = "6") Integer dolorEva,
			String dolorZona,
			@Schema(allowableValues = {"IZQUIERDA", "DERECHA", "BILATERAL", "NO_APLICA"}) String dolorLateralidad,
			@Schema(allowableValues = {"MEJOR", "IGUAL", "PEOR", "SIN_REFERENCIA"}) String evolucion,
			String objetivoSesion,
			String limitacionFuncional) {
	}

	@Schema(name = "EvaluacionPrevia", description = "Lo minimo para poder comparar")
	public record PreviaResponse(Instant iniciadaEn, Integer dolorEva, String evolucion) {
	}

	public static SesionResponse de(SesionView vista) {
		var evaluacion = vista.evaluacion();
		return new SesionResponse(
				vista.id(), vista.consultorioId(), vista.historiaClinicaId(), vista.casoId(),
				vista.turnoId(),
				vista.ofertaId(), vista.profesionalId(), vista.estado(), vista.iniciadaEn(),
				vista.borrador(), vista.borradorGuardadoEn(), vista.version(),
				new EvaluacionResponse(
						nombre(evaluacion.modo()),
						evaluacion.motivoClinico(),
						evaluacion.dolorEva(),
						evaluacion.dolorZona(),
						nombre(evaluacion.dolorLateralidad()),
						nombre(evaluacion.evolucion()),
						evaluacion.objetivoSesion(),
						evaluacion.limitacionFuncional()),
				vista.evaluadaEn(),
				vista.previa() == null ? null : new PreviaResponse(
						vista.previa().iniciadaEn(),
						vista.previa().dolorEva(),
						vista.previa().evolucion()),
				vista.numeroSesion(),
				vista.numeroEnCaso(),
				vista.numeroSesion() == null ? null : new CierreResponse(
						nombre(vista.cierre().asistencia()),
						vista.cierre().notaDeCierre(),
						vista.cierre().respuestaTratamiento(),
						nombre(vista.cierre().tolerancia()),
						vista.cierre().indicaciones(),
						nombre(vista.cierre().proximaConducta())),
				vista.cerradaEn(),
				vista.ultimoNumeroVersion(),
				vista.fueEnmendada(),
				vista.derivacionId(),
				vista.claseId(),
				vista.claseTitulo(),
				vista.motivoSinTurno(),
				vista.enmendableHasta(),
				vista.avisos().stream()
						.map(a -> new AvisoDeAtencionResponse(
								a.codigo(), a.mensaje(), a.importe(), a.moneda(), a.concepto()))
						.toList());
	}

	/** Los enums viajan como texto para que el cliente no dependa del enum de este modulo. */
	private static String nombre(Enum<?> valor) {
		return valor == null ? null : valor.name();
	}
}
