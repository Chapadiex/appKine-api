package com.akine.encounter.domain.evolucion;

import com.akine.encounter.domain.evolucion.LecturaDelCaso.CambioDelDolor;
import com.akine.encounter.domain.evolucion.LecturaDelCaso.Estado;
import com.akine.encounter.domain.evolucion.LecturaDelCaso.ItemParaHoy;
import com.akine.encounter.domain.evolucion.LecturaDelCaso.SesionLeida;
import com.akine.encounter.domain.evolucion.MarcasDeSeguimiento.Marca;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MarcasDeSeguimientoTest {

	private static final LocalDate HOY = LocalDate.of(2026, 12, 10);

	private static SesionLeida presente(LocalDate fecha) {
		return new SesionLeida(1L, 1, fecha, true, 5, null, null, null, List.of(), null, null, false);
	}

	private static SesionLeida ausente(LocalDate fecha) {
		return new SesionLeida(2L, 2, fecha, false, null, null, null, null, List.of(), null, null, false);
	}

	private static CambioDelDolor dolor(Estado estado, int sesiones) {
		return new CambioDelDolor(estado, sesiones, BigDecimal.TEN, BigDecimal.ONE, 7, 6, null, "texto");
	}

	private static LecturaDelCaso lectura(CambioDelDolor dolor, List<ItemParaHoy> paraHoy, SesionLeida... sesiones) {
		return new LecturaDelCaso(null, List.of(sesiones), dolor, null, null, null, paraHoy, null);
	}

	private static AnalisisDeEvolucion analisis(CodigoDeHallazgo... codigos) {
		return new AnalisisDeEvolucion(0, 0, null, null, null, java.util.Arrays.stream(codigos)
				.map(c -> new Hallazgo(c, Hallazgo.Severidad.ATENCION, List.of(), List.of(), Map.of()))
				.toList());
	}

	private static List<Marca> marcas(LecturaDelCaso lectura, AnalisisDeEvolucion analisis) {
		return MarcasDeSeguimiento.de(lectura, analisis, HOY.minusDays(60), HOY);
	}

	@Test
	void un_caso_que_viene_bien_no_tiene_marcas() {
		LecturaDelCaso bien = lectura(dolor(Estado.MEJORA_IMPORTANTE, 6),
				List.of(new ItemParaHoy("AUTORIZACIONES", "quedan 8", false, 8, null, null, false)),
				presente(HOY.minusDays(3)));

		assertThat(marcas(bien, analisis())).isEmpty();
	}

	@ParameterizedTest
	@EnumSource(value = Estado.class, names = {"SIN_CAMBIO", "EMPEORA", "MEJORA"})
	void dolor_sin_mejora_con_cuatro_sesiones(Estado estado) {
		assertThat(marcas(lectura(dolor(estado, 4), List.of(), presente(HOY)), analisis()))
				.containsExactly(Marca.SIN_MEJORA_DE_DOLOR);
	}

	@ParameterizedTest
	@EnumSource(value = Estado.class, names = {"POCOS_DATOS", "EMPEZO_BAJO", "MEJORA_IMPORTANTE"})
	void sin_marca_de_dolor_si_mejora_o_no_hay_datos(Estado estado) {
		assertThat(marcas(lectura(dolor(estado, 4), List.of(), presente(HOY)), analisis())).isEmpty();
	}

	@Test
	void sin_marca_de_dolor_con_menos_de_cuatro_sesiones() {
		assertThat(marcas(lectura(dolor(Estado.SIN_CAMBIO, 3), List.of(), presente(HOY)), analisis())).isEmpty();
	}

	@Test
	void frecuencia_y_adherencia_salen_de_los_hallazgos_de_m31() {
		LecturaDelCaso lectura = lectura(null, List.of(), presente(HOY));

		assertThat(marcas(lectura, analisis(CodigoDeHallazgo.FRECUENCIA_BAJO_PLAN)))
				.containsExactly(Marca.FRECUENCIA_BAJO_PLAN);
		assertThat(marcas(lectura, analisis(CodigoDeHallazgo.BAJA_ADHERENCIA)))
				.containsExactly(Marca.BAJA_ADHERENCIA);
		assertThat(marcas(lectura, analisis(CodigoDeHallazgo.DOLOR_SIN_MEJORA))).isEmpty();
	}

	@Test
	void reevaluacion_pendiente_es_el_reevaluar_de_para_hoy() {
		LecturaDelCaso lectura = lectura(null, List.of(new ItemParaHoy("REEVALUAR", "Reevaluar hoy", true)),
				presente(HOY));

		assertThat(marcas(lectura, analisis())).containsExactly(Marca.REEVALUACION_PENDIENTE);
	}

	@Test
	void autorizaciones_por_agotarse_con_tres_o_menos() {
		LecturaDelCaso pocas = lectura(null, List.of(
				new ItemParaHoy("AUTORIZACIONES", "quedan 8", false, 8, null, null, false),
				new ItemParaHoy("AUTORIZACIONES", "quedan 3", true, 3, null, null, false)), presente(HOY));
		LecturaDelCaso muchas = lectura(null, List.of(
				new ItemParaHoy("AUTORIZACIONES", "quedan 4", false, 4, null, null, false)), presente(HOY));

		assertThat(marcas(pocas, analisis())).containsExactly(Marca.AUTORIZACIONES_POR_AGOTARSE);
		assertThat(MarcasDeSeguimiento.autorizacionesRestantes(pocas)).isEqualTo(3);
		assertThat(marcas(muchas, analisis())).isEmpty();
	}

	@Test
	void sin_sesiones_presentes_en_14_dias() {
		LecturaDelCaso hace14 = lectura(null, List.of(), presente(HOY.minusDays(14)), ausente(HOY.minusDays(2)));
		LecturaDelCaso hace13 = lectura(null, List.of(), presente(HOY.minusDays(13)));

		assertThat(marcas(hace14, analisis())).containsExactly(Marca.SIN_SESIONES_14_DIAS);
		assertThat(MarcasDeSeguimiento.diasSinSesiones(hace14, null, HOY)).isEqualTo(14);
		assertThat(marcas(hace13, analisis())).isEmpty();
	}

	@Test
	void sin_ninguna_sesion_cuenta_desde_la_apertura() {
		LecturaDelCaso vacia = lectura(null, List.of());

		assertThat(MarcasDeSeguimiento.de(vacia, analisis(), HOY.minusDays(20), HOY))
				.containsExactly(Marca.SIN_SESIONES_14_DIAS);
		assertThat(MarcasDeSeguimiento.de(vacia, analisis(), HOY.minusDays(5), HOY)).isEmpty();
	}
}
