package com.akine.encounter.api.dto;

import com.akine.encounter.application.EvolucionDelPacienteService.CasoResumido;
import com.akine.encounter.application.EvolucionDelPacienteService.ResumenDeLaPersona;
import com.akine.encounter.domain.evolucion.EpisodiosDelPaciente.ResumenDeCaso;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * Los casos de una historia en la sede, resumidos para la pestana Evolucion del paciente.
 *
 * <p>Los tipos anidados llevan el prefijo {@code EvolucionDeLaPersona} por
 * {@code SchemaNameCollisionTest}.
 */
@Schema(description = "Resumen de los casos de una historia clinica en la sede: activos primero, "
		+ "luego por apertura descendente. Se calcula al leer y no se guarda")
public record EvolucionDeLaPersonaResponse(

		@Schema(description = "Historia clinica", example = "12")
		long historiaClinicaId,

		@Schema(description = "Los casos de la historia en la sede")
		List<EvolucionDeLaPersonaCaso> casos) {

	public static EvolucionDeLaPersonaResponse de(ResumenDeLaPersona resumen) {
		return new EvolucionDeLaPersonaResponse(resumen.historiaClinicaId(),
				resumen.casos().stream().map(c -> EvolucionDeLaPersonaCaso.de(c, resumen.zona())).toList());
	}

	@Schema(description = "Un caso de la historia, resumido")
	public record EvolucionDeLaPersonaCaso(
			@Schema(example = "41") long casoId,
			@Schema(description = "Numero del caso dentro de la historia", example = "4") int numeroCaso,
			@Schema(description = "ACTIVO o CERRADO", example = "ACTIVO") String estado,
			@Schema(description = "Zona y lado mas frecuentes del dolor en sus sesiones",
					example = "Rodilla derecha") String problema,
			@Schema(description = "Zona del caso. Todavia ausente") String zona,
			@Schema(description = "Lado del problema", example = "DERECHA",
					allowableValues = {"IZQUIERDA", "DERECHA", "BILATERAL"}) String lateralidad,
			@Schema(description = "Diagnostico presuntivo") String diagnostico,
			@Schema(description = "Fecha de apertura, en la zona de la sede") LocalDate abiertoEn,
			@Schema(description = "Fecha de cierre. Ausente si sigue activo") LocalDate cerradoEn,
			@Schema(description = "Motivo de cierre. Ausente si sigue activo") String motivoCierre,
			@Schema(description = "Sesiones presentes", example = "13") int sesiones,
			@Schema(description = "EVA de la primera sesion presente que la tiene") Integer dolorInicial,
			@Schema(description = "EVA de la ultima sesion presente que la tiene") Integer dolorFinal,
			@Schema(description = "El profesional con mas sesiones") String profesionalPrincipal,
			@Schema(description = "Hasta 6 medidas, las de mas tomas")
			List<EvolucionDeLaPersonaMedida> medidas,
			@Schema(description = "El caso cerrado mas reciente, anterior a este, con el mismo problema. "
					+ "Ausente si no hay") Long comparableCon) {

		static EvolucionDeLaPersonaCaso de(CasoResumido caso, ZoneId zona) {
			ResumenDeCaso r = caso.resumen();
			return new EvolucionDeLaPersonaCaso(r.caso().casoId(), r.caso().numeroCaso(), r.caso().estado(),
					r.problema(), null, r.lateralidad(), r.caso().diagnostico(), fecha(r.caso().abiertoEn(), zona),
					fecha(r.caso().cerradoEn(), zona), r.caso().motivoCierre(), r.sesiones(), r.dolorInicial(),
					r.dolorFinal(), caso.profesionalPrincipal(),
					r.medidas().stream()
							.map(m -> new EvolucionDeLaPersonaMedida(m.nombre(), m.unidad(), m.lateralidad(),
									m.inicial(), m.valorFinal()))
							.toList(),
					r.comparableCon());
		}

		private static LocalDate fecha(Instant instante, ZoneId zona) {
			return instante == null ? null : instante.atZone(zona).toLocalDate();
		}
	}

	@Schema(description = "Una medida del caso: su primer y su ultimo valor")
	public record EvolucionDeLaPersonaMedida(
			@Schema(example = "Flexion de rodilla") String nombre,
			@Schema(example = "grados") String unidad,
			@Schema(example = "DERECHA") String lateralidad,
			@Schema(description = "Primer valor", example = "95") BigDecimal inicial,
			@JsonProperty("final")
			@Schema(name = "final", description = "Ultimo valor", example = "118") BigDecimal valorFinal) {
	}
}
