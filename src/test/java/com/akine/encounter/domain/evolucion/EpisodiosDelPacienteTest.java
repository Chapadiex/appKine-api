package com.akine.encounter.domain.evolucion;

import static org.assertj.core.api.Assertions.assertThat;

import com.akine.encounter.domain.evolucion.EpisodiosDelPaciente.Caso;
import com.akine.encounter.domain.evolucion.EpisodiosDelPaciente.Comparacion;
import com.akine.encounter.domain.evolucion.EpisodiosDelPaciente.PuntoNumerado;
import com.akine.encounter.domain.evolucion.EpisodiosDelPaciente.ResumenDeCaso;
import com.akine.encounter.domain.evolucion.EpisodiosDelPaciente.SesionDeCaso;
import com.akine.encounter.domain.evolucion.EpisodiosDelPaciente.Toma;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/** El resumen de los casos de una persona y la comparacion de episodios. */
class EpisodiosDelPacienteTest {

	private static final Instant BASE = Instant.parse("2026-01-01T12:00:00Z");
	private static final Caso VIEJO = new Caso(1L, 1, "CERRADO", "Gonalgia", BASE, BASE.plus(60, ChronoUnit.DAYS),
			"Alta");
	private static final Caso OTRO = new Caso(2L, 2, "CERRADO", "Omalgia", BASE.plus(70, ChronoUnit.DAYS),
			BASE.plus(90, ChronoUnit.DAYS), "Alta");
	private static final Caso ACTUAL = new Caso(3L, 3, "ACTIVO", "Gonalgia", BASE.plus(200, ChronoUnit.DAYS),
			null, null);

	@Test
	void resumeCadaCasoYOrdenaActivosPrimero() {
		List<SesionDeCaso> sesiones = new ArrayList<>();
		sesiones.add(sesion(3L, 30, 210, true, 7, "rodilla", "DERECHA", 5L, toma("ROM", 95)));
		sesiones.add(sesion(3L, 31, 217, false, null, null, null, 6L));
		sesiones.add(sesion(3L, 32, 224, true, 4, "rodilla", "DERECHA", 6L, toma("ROM", 110), toma("LEFS", 40)));
		sesiones.add(sesion(3L, 33, 231, true, 3, "rodilla", "DERECHA", 6L, toma("ROM", 118)));
		sesiones.add(sesion(1L, 10, 10, true, 8, "Rodilla derecha", "DERECHA", 5L, toma("ROM", 90)));
		sesiones.add(sesion(2L, 20, 80, true, 6, "hombro", "IZQUIERDA", 5L));

		List<ResumenDeCaso> resumen = EpisodiosDelPaciente.resumir(List.of(VIEJO, OTRO, ACTUAL), sesiones);

		assertThat(resumen).extracting(r -> r.caso().casoId()).containsExactly(3L, 2L, 1L);
		ResumenDeCaso actual = resumen.getFirst();
		assertThat(actual.problema()).isEqualTo("Rodilla derecha");
		assertThat(actual.lateralidad()).isEqualTo("DERECHA");
		assertThat(actual.sesiones()).isEqualTo(3);
		assertThat(actual.dolorInicial()).isEqualTo(7);
		assertThat(actual.dolorFinal()).isEqualTo(3);
		assertThat(actual.profesionalPrincipal()).isEqualTo(6L);
		assertThat(actual.medidas()).extracting(EpisodiosDelPaciente.MedidaResumida::nombre)
				.containsExactly("ROM", "LEFS");
		assertThat(actual.medidas().getFirst().inicial()).isEqualByComparingTo("95");
		assertThat(actual.medidas().getFirst().valorFinal()).isEqualByComparingTo("118");
		assertThat(actual.comparableCon()).isEqualTo(1L);
		assertThat(resumen.get(1).comparableCon()).isNull();
		assertThat(resumen.get(2).comparableCon()).isNull();
	}

	@Test
	void unCasoSinSesionesSeResumeVacio() {
		ResumenDeCaso resumen = EpisodiosDelPaciente.resumir(List.of(ACTUAL), List.of()).getFirst();

		assertThat(resumen.sesiones()).isZero();
		assertThat(resumen.problema()).isNull();
		assertThat(resumen.dolorInicial()).isNull();
		assertThat(resumen.comparableCon()).isNull();
	}

	@Test
	void comparaPorNumeroDeSesionPresenteYSoloLasMedidasDeLosDos() {
		List<SesionDeCaso> actual = List.of(
				sesion(3L, 30, 210, true, 7, "rodilla", "DERECHA", 5L, toma("ROM", 95), toma("LEFS", 40)),
				sesion(3L, 31, 214, false, null, null, null, 5L),
				sesion(3L, 32, 217, true, 5, "rodilla", "DERECHA", 5L, toma("ROM", 105)));
		List<SesionDeCaso> anterior = List.of(
				sesion(1L, 11, 17, true, null, "rodilla", "DERECHA", 5L, toma("ROM", 92)),
				sesion(1L, 10, 10, true, 8, "rodilla", "DERECHA", 5L, toma("ROM", 90)));

		Comparacion comparacion = EpisodiosDelPaciente.comparar(ACTUAL, actual, VIEJO, anterior);

		assertThat(comparacion.actual().dolor()).extracting(PuntoNumerado::numero).containsExactly(1, 2);
		assertThat(comparacion.anterior().dolor()).singleElement()
				.satisfies(p -> assertThat(p.valor()).isEqualByComparingTo("8"));
		assertThat(comparacion.actual().problema()).isEqualTo("Rodilla derecha");
		assertThat(comparacion.medidas()).singleElement().satisfies(m -> {
			assertThat(m.nombre()).isEqualTo("ROM");
			assertThat(m.actual()).extracting(PuntoNumerado::numero).containsExactly(1, 2);
			assertThat(m.anterior()).extracting(p -> p.valor().intValue()).containsExactly(90, 92);
		});
	}

	@Test
	void conZonaDelCasoElProblemaYElLadoSalenDelCasoYNoDeLasSesiones() {
		Caso conZona = new Caso(3L, 3, "ACTIVO", "Lumbalgia", BASE.plus(200, ChronoUnit.DAYS), null, null,
				"LUMBAR", "NO_APLICA");
		List<SesionDeCaso> sesiones = List.of(sesion(3L, 30, 210, true, 7, "rodilla", "DERECHA", 5L));

		ResumenDeCaso resumen = EpisodiosDelPaciente.resumir(List.of(conZona), sesiones).getFirst();

		assertThat(resumen.problema()).isEqualTo("Columna lumbar");
		assertThat(resumen.lateralidad()).isNull();
		assertThat(EpisodiosDelPaciente.comparar(conZona, sesiones, VIEJO, List.of()).actual().problema())
				.isEqualTo("Columna lumbar");
	}

	@Test
	void sinZonaDelCasoElProblemaSigueSaliendoDeLasSesiones() {
		List<SesionDeCaso> sesiones = List.of(sesion(3L, 30, 210, true, 7, "rodilla", "IZQUIERDA", 5L));

		ResumenDeCaso resumen = EpisodiosDelPaciente.resumir(List.of(ACTUAL), sesiones).getFirst();

		assertThat(resumen.problema()).isEqualTo("Rodilla izquierda");
		assertThat(resumen.lateralidad()).isEqualTo("IZQUIERDA");
	}

	@Test
	void conZonaEnLosDosCasosComparableConComparaZonaYLado() {
		Caso viejo = new Caso(1L, 1, "CERRADO", "Gonalgia", BASE, BASE.plus(60, ChronoUnit.DAYS), "Alta",
				"RODILLA", "DERECHA");
		Caso otroLado = new Caso(2L, 2, "CERRADO", "Gonalgia", BASE.plus(70, ChronoUnit.DAYS),
				BASE.plus(90, ChronoUnit.DAYS), "Alta", "RODILLA", "IZQUIERDA");
		Caso actual = new Caso(3L, 3, "ACTIVO", "Gonalgia", BASE.plus(200, ChronoUnit.DAYS), null, null,
				"RODILLA", "DERECHA");
		// Las sesiones dicen otra cosa: con zona en los dos casos, manda la zona.
		List<SesionDeCaso> sesiones = List.of(
				sesion(1L, 10, 10, true, 8, "pierna", "DERECHA", 5L),
				sesion(2L, 20, 80, true, 6, "rodilla", "DERECHA", 5L),
				sesion(3L, 30, 210, true, 7, "rodilla", "DERECHA", 5L));

		List<ResumenDeCaso> resumen = EpisodiosDelPaciente.resumir(List.of(viejo, otroLado, actual), sesiones);

		assertThat(resumen.getFirst().problema()).isEqualTo("Rodilla derecha");
		assertThat(resumen.getFirst().comparableCon()).isEqualTo(1L);
		assertThat(resumen.get(1).problema()).isEqualTo("Rodilla izquierda");
		assertThat(resumen.get(1).comparableCon()).isNull();
	}

	@Test
	void siUnoNoTieneZonaComparableConComparaElTextoDelProblema() {
		Caso actual = new Caso(3L, 3, "ACTIVO", "Gonalgia", BASE.plus(200, ChronoUnit.DAYS), null, null,
				"RODILLA", "DERECHA");
		List<SesionDeCaso> sesiones = List.of(sesion(1L, 10, 10, true, 8, "rodilla", "DERECHA", 5L));

		List<ResumenDeCaso> resumen = EpisodiosDelPaciente.resumir(List.of(VIEJO, actual), sesiones);

		assertThat(resumen.getFirst().comparableCon()).isEqualTo(1L);
	}

	private static SesionDeCaso sesion(long caso, long id, int dia, boolean presente, Integer dolor, String zona,
			String lado, Long profesional, Toma... tomas) {
		return new SesionDeCaso(caso, id, BASE.plus(dia, ChronoUnit.DAYS), presente, dolor, zona, lado, profesional,
				List.of(tomas));
	}

	private static Toma toma(String codigo, int valor) {
		return new Toma(codigo, codigo, "u", "DERECHA", BigDecimal.valueOf(valor));
	}
}
