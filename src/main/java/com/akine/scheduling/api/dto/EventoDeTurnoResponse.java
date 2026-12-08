package com.akine.scheduling.api.dto;

import com.akine.scheduling.application.EventoDeTurnoView;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

/**
 * Una transicion del turno (RF-M12-008).
 *
 * <p>El historial es <b>append-only</b>: no existe endpoint para editarlo ni para borrarlo, y
 * tampoco existe la operacion del lado del repositorio.
 */
@Schema(
		name = "EventoDeTurno",
		description = "Transicion registrada de un turno: quien, cuando, de que estado a cual y "
				+ "con que motivo.")
public record EventoDeTurnoResponse(

		@Schema(example = "9001")
		long id,

		// CUIDADO: esta lista se escribe a mano y NO la verifica ningun gate. El drift del
		// contrato compara el YAML contra lo que las anotaciones generan, asi que una lista
		// incompleta produce un YAML coherente con una anotacion equivocada y el build pasa.
		// Ya paso: 05.04 agrego LLEGADA y LLEGADA_DESHECHA al enum del dominio y esta lista
		// quedo vieja; el backend emitia dos tipos que el contrato declaraba imposibles, asi que
		// el cliente generado no los tenia y el historial los mostraba sin rotulo.
		// Al agregar un valor a TipoEventoTurno hay que agregarlo TAMBIEN aca.
		@Schema(
				description = "RESERVA y REPROGRAMACION terminan las dos en RESERVADO; el tipo es lo "
						+ "que las distingue.",
				allowableValues = {
						"RESERVA", "CONFIRMACION", "CANCELACION", "REPROGRAMACION", "AUSENCIA",
						"LLEGADA", "LLEGADA_DESHECHA", "CAMBIO_DE_CONTEXTO", "OBSERVACIONES", "PRACTICA_CAMBIADA"},
				example = "CANCELACION")
		String tipo,

		@Schema(description = "Ausente solo en el evento de RESERVA.", example = "CONFIRMADO")
		String estadoAnterior,

		@Schema(example = "CANCELADO")
		String estadoNuevo,

		@Schema(description = "Obligatorio en cancelacion y reprogramacion.", example = "El paciente aviso que no puede venir")
		String motivo,

		@Schema(description = "Solo en una reprogramacion: de donde vino el turno.", example = "2026-09-15T12:00:00Z")
		Instant inicioAnterior,

		@Schema(example = "2026-09-15T12:45:00Z")
		Instant finAnterior,

		@Schema(example = "2026-09-22T12:00:00Z")
		Instant inicioNuevo,

		@Schema(example = "2026-09-22T12:45:00Z")
		Instant finNuevo,

		@Schema(
				description = "Cuenta que lo hizo. Ausente cuando lo hizo el sistema, o —en los "
						+ "eventos reconstruidos por la migracion V38— cuando el dato no existia.",
				example = "12")
		Long actorCuentaId,

		@Schema(
				description = "Nombre de esa cuenta. Ausente si lo hizo el sistema o la cuenta ya no "
						+ "resuelve.",
				example = "Ana Recepcion")
		String actorNombre,

		@Schema(example = "2026-09-10T11:20:00Z")
		Instant ocurridoEn,

		@Schema(description = "Solo en una reprogramacion: membership del profesional antes del cambio. "
				+ "Ausente en las reprogramaciones anteriores a la migracion V131.", example = "31")
		Long profesionalAnteriorId,

		@Schema(description = "Solo en una reprogramacion: membership del profesional despues del cambio.",
				example = "32")
		Long profesionalNuevoId,

		@Schema(description = "Solo en una reprogramacion: box antes del cambio.", example = "4")
		Long espacioAnteriorId,

		@Schema(description = "Solo en una reprogramacion: box despues del cambio.", example = "5")
		Long espacioNuevoId,

		@Schema(description = "Turno al que pertenece el evento. Distinto del pedido cuando el turno nacio "
				+ "de un cambio de sede: el historial incluye los eventos de sus turnos de origen, de las sedes "
				+ "que el lector puede ver.", example = "4100")
		Long turnoId,

		@Schema(description = "Sede de ese turno", example = "3")
		Long consultorioId) {

	public static EventoDeTurnoResponse de(EventoDeTurnoView vista) {
		return new EventoDeTurnoResponse(
				vista.id(), vista.tipo(), vista.estadoAnterior(), vista.estadoNuevo(),
				vista.motivo(), vista.inicioAnterior(), vista.finAnterior(),
				vista.inicioNuevo(), vista.finNuevo(), vista.actorCuentaId(), vista.actorNombre(),
				vista.ocurridoEn(), vista.profesionalAnteriorId(), vista.profesionalNuevoId(),
				vista.espacioAnteriorId(), vista.espacioNuevoId(), vista.turnoId(), vista.consultorioId());
	}
}
