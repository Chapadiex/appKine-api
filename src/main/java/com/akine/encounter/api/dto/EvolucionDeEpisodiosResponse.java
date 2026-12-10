package com.akine.encounter.api.dto;

import com.akine.encounter.application.EvolucionDelPacienteService.ComparacionDeEpisodios;
import com.akine.encounter.domain.evolucion.EpisodiosDelPaciente;
import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * Dos episodios de la misma historia alineados por numero de sesion presente.
 *
 * <p>Los tipos anidados llevan el prefijo {@code EvolucionDeEpisodios} por
 * {@code SchemaNameCollisionTest}.
 */
@Schema(description = "Dos casos de la misma historia alineados por numero de sesion presente (1, 2, "
		+ "3...). Se calcula al leer y no se guarda")
public record EvolucionDeEpisodiosResponse(
		@Schema(description = "El caso pedido") EvolucionDeEpisodiosEpisodio actual,
		@Schema(description = "El caso con el que se compara") EvolucionDeEpisodiosEpisodio anterior,
		@Schema(description = "Las medidas que estan en los dos casos, con el mismo codigo y lado")
		List<EvolucionDeEpisodiosMedida> medidas) {

	public static EvolucionDeEpisodiosResponse de(ComparacionDeEpisodios vista) {
		EpisodiosDelPaciente.Comparacion c = vista.comparacion();
		return new EvolucionDeEpisodiosResponse(
				EvolucionDeEpisodiosEpisodio.de(c.actual(), vista.zona()),
				EvolucionDeEpisodiosEpisodio.de(c.anterior(), vista.zona()),
				c.medidas().stream()
						.map(m -> new EvolucionDeEpisodiosMedida(m.nombre(), m.unidad(), m.lateralidad(),
								puntos(m.actual()), puntos(m.anterior())))
						.toList());
	}

	private static List<EvolucionDeEpisodiosPunto> puntos(List<EpisodiosDelPaciente.PuntoNumerado> puntos) {
		return puntos.stream().map(p -> new EvolucionDeEpisodiosPunto(p.numero(), p.valor())).toList();
	}

	@Schema(description = "Un episodio: el caso y su serie de dolor")
	public record EvolucionDeEpisodiosEpisodio(
			@Schema(example = "41") long casoId,
			@Schema(example = "4") int numeroCaso,
			@Schema(description = "Zona y lado mas frecuentes del dolor", example = "Rodilla derecha")
			String problema,
			@Schema(description = "Fecha de apertura, en la zona de la sede") LocalDate abiertoEn,
			@Schema(description = "Fecha de cierre. Ausente si sigue activo") LocalDate cerradoEn,
			@Schema(description = "EVA por numero de sesion presente") List<EvolucionDeEpisodiosPunto> dolor) {

		static EvolucionDeEpisodiosEpisodio de(EpisodiosDelPaciente.Episodio e, ZoneId zona) {
			return new EvolucionDeEpisodiosEpisodio(e.caso().casoId(), e.caso().numeroCaso(), e.problema(),
					fecha(e.caso().abiertoEn(), zona), fecha(e.caso().cerradoEn(), zona), puntos(e.dolor()));
		}

		private static LocalDate fecha(Instant instante, ZoneId zona) {
			return instante == null ? null : instante.atZone(zona).toLocalDate();
		}
	}

	@Schema(description = "Una medida en los dos episodios")
	public record EvolucionDeEpisodiosMedida(
			@Schema(example = "Flexion de rodilla") String nombre,
			@Schema(example = "grados") String unidad,
			@Schema(example = "DERECHA") String lateralidad,
			@Schema(description = "Valores del caso pedido") List<EvolucionDeEpisodiosPunto> actual,
			@Schema(description = "Valores del caso comparado") List<EvolucionDeEpisodiosPunto> anterior) {
	}

	@Schema(description = "Un valor por numero de sesion presente")
	public record EvolucionDeEpisodiosPunto(
			@Schema(description = "Numero de sesion presente dentro del caso, desde 1", example = "3") int numero,
			@Schema(example = "5") BigDecimal valor) {
	}
}
