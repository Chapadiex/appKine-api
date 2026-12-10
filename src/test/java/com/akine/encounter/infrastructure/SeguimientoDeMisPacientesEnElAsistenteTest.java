package com.akine.encounter.infrastructure;

import com.akine.assistant.spi.ActorDelAsistente;
import com.akine.assistant.spi.ContextoDeConsulta;
import com.akine.assistant.spi.ResultadoDeHerramienta;
import com.akine.encounter.application.SeguimientoDeMisPacientesService;
import com.akine.encounter.application.SeguimientoDeMisPacientesService.CasoEnSeguimiento;
import com.akine.encounter.application.SeguimientoDeMisPacientesService.Seguimiento;
import com.akine.encounter.domain.evolucion.AnalisisDeEvolucion;
import com.akine.encounter.domain.evolucion.ConfiguracionDeEvolucion;
import com.akine.encounter.domain.evolucion.LecturaDelCaso;
import com.akine.encounter.domain.evolucion.LecturaDelCaso.ItemParaHoy;
import com.akine.encounter.domain.evolucion.LecturaDelCaso.SesionLeida;
import com.akine.encounter.domain.evolucion.MarcasDeSeguimiento.Marca;
import com.akine.encounter.domain.evolucion.UmbralesDeEvolucion;
import com.akine.organization.spi.DenialKind;
import com.akine.organization.spi.PermissionDecision;
import com.akine.organization.spi.PermissionEvaluator;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SeguimientoDeMisPacientesEnElAsistenteTest {

	private static final ActorDelAsistente ACTOR = new ActorDelAsistente(11L, false, 7L, 3L, "PROFESIONAL");
	private static final LocalDate HOY = LocalDate.of(2026, 12, 10);
	private static final ContextoDeConsulta CTX = new ContextoDeConsulta(HOY,
			ZoneId.of("America/Argentina/Cordoba"), null);

	private final SeguimientoDeMisPacientesService servicio = mock(SeguimientoDeMisPacientesService.class);
	private final PermissionEvaluator evaluador = mock(PermissionEvaluator.class);

	private SeguimientoDeMisPacientesEnElAsistente herramienta(boolean pestana) {
		return new SeguimientoDeMisPacientesEnElAsistente(servicio, evaluador,
				new ConfiguracionDeEvolucion(false, UmbralesDeEvolucion.porDefecto(), pestana));
	}

	private void conPermiso(boolean concedido) {
		when(evaluador.evaluate(any())).thenReturn(concedido ? PermissionDecision.concedida("CONSULTORIO", false)
				: PermissionDecision.rechazada(DenialKind.NO_PERMISSION));
	}

	private static CasoEnSeguimiento caso(long id, List<Marca> marcas) {
		LecturaDelCaso lectura = new LecturaDelCaso("Hombro izquierdo",
				List.of(new SesionLeida(1L, 1, HOY.minusDays(20), true, 6, null, null, null, List.of(), 500L, null,
						false)),
				new LecturaDelCaso.CambioDelDolor(LecturaDelCaso.Estado.SIN_CAMBIO, 4, new BigDecimal("6"),
						new BigDecimal("6"), 6, 6, new BigDecimal("4"), "Sin cambio importante"),
				null, null, null,
				List.of(new ItemParaHoy("AUTORIZACIONES", "Autorización: quedan 2 autorizadas", true, 2, null, null,
						false)),
				null);
		AnalisisDeEvolucion analisis = new AnalisisDeEvolucion(4, 4, null, null,
				new AnalisisDeEvolucion.Indicadores(null, null, null, List.of(),
						new AnalisisDeEvolucion.Adherencia(10, 4, 4, 0, 0, 40),
						new AnalisisDeEvolucion.Frecuencia(4, new BigDecimal("0.8"), 2), List.of()),
				List.of());
		return new CasoEnSeguimiento(id, (int) id, 2000 + id, "Perez, Ana", HOY.minusDays(60), marcas, lectura,
				analisis);
	}

	@Test
	void describe_la_herramienta_diferida_con_criterio_opcional() {
		SeguimientoDeMisPacientesEnElAsistente h = herramienta(true);
		assertThat(h.nombre()).isEqualTo("seguimiento_de_mis_pacientes");
		assertThat(h.diferida()).isTrue();
		assertThat(h.esquemaEntrada()).contains("\"criterio\"", "SIN_MEJORA_DE_DOLOR", "SIN_SESIONES_14_DIAS",
				"\"additionalProperties\":false").doesNotContain("required");
		assertThat(h.descripcion()).contains("no aconseja");
	}

	@Test
	void disponible_solo_con_hc_read_y_la_pestana_prendida() {
		conPermiso(true);
		assertThat(herramienta(true).disponiblePara(ACTOR)).isTrue();
		assertThat(herramienta(false).disponiblePara(ACTOR)).isFalse();
		conPermiso(false);
		assertThat(herramienta(true).disponiblePara(ACTOR)).isFalse();
	}

	@Test
	void sin_permiso_no_llama_al_servicio() {
		conPermiso(false);

		ResultadoDeHerramienta r = herramienta(true).ejecutar(ACTOR, Map.of(), CTX);

		assertThat(r.sinPermiso()).isTrue();
		verifyNoInteractions(servicio);
	}

	@Test
	void si_el_servicio_rechaza_devuelve_sin_permiso() {
		conPermiso(true);
		when(servicio.seguimiento(any(), eq(3L))).thenThrow(new AccessDeniedException("no"));

		assertThat(herramienta(true).ejecutar(ACTOR, Map.of(), CTX).sinPermiso()).isTrue();
	}

	@Test
	void una_fila_por_caso_marcado_con_las_cifras_y_la_sede_del_actor() {
		conPermiso(true);
		when(servicio.seguimiento(any(), eq(3L))).thenReturn(new Seguimiento(List.of(
				caso(1, List.of(Marca.SIN_MEJORA_DE_DOLOR, Marca.AUTORIZACIONES_POR_AGOTARSE,
						Marca.SIN_SESIONES_14_DIAS)),
				caso(2, List.of())), false, HOY));

		ResultadoDeHerramienta r = herramienta(true).ejecutar(ACTOR, Map.of(), CTX);

		verify(servicio).seguimiento(argThat(a -> a.consultorioId() == 3L && a.contextOrganizationId() == 7L
				&& a.accountId() == 11L), eq(3L));
		assertThat(r.filas()).singleElement().satisfies(f -> assertThat(f)
				.containsEntry("persona_id", 2001L).containsEntry("persona", "Perez, Ana")
				.containsEntry("caso_id", 1L)
				.containsEntry("marcas", "SIN_MEJORA_DE_DOLOR,AUTORIZACIONES_POR_AGOTARSE,SIN_SESIONES_14_DIAS")
				.containsEntry("dolor_inicio", 6).containsEntry("dolor_hoy", 6)
				.containsEntry("dolor_cambio", "SIN_CAMBIO")
				.containsEntry("sesiones_por_semana", new BigDecimal("0.8"))
				.containsEntry("sesiones_por_semana_del_plan", 2)
				.containsEntry("citas", 10).containsEntry("inasistencias", 4)
				.containsEntry("autorizaciones_restantes", 2)
				.containsEntry("ultima_sesion", "2026-11-20").containsEntry("dias_sin_sesion", 20)
				.doesNotContainKeys("problema", "diagnostico", "texto"));
		assertThat(r.resumen()).containsEntry("casos_revisados", 2);
		assertThat(r.advertencias()).containsExactly("Se revisaron 2 casos activos en los que estás en el equipo.");
	}

	@Test
	void el_criterio_filtra_por_una_marca() {
		conPermiso(true);
		when(servicio.seguimiento(any(), eq(3L))).thenReturn(new Seguimiento(List.of(
				caso(1, List.of(Marca.SIN_MEJORA_DE_DOLOR)),
				caso(2, List.of(Marca.REEVALUACION_PENDIENTE)),
				caso(3, List.of(Marca.FRECUENCIA_BAJO_PLAN, Marca.BAJA_ADHERENCIA))), false, HOY));

		assertThat(herramienta(true).ejecutar(ACTOR, Map.of("criterio", "reevaluacion_pendiente"), CTX).filas())
				.extracting(f -> f.get("caso_id")).containsExactly(2L);
		assertThat(herramienta(true).ejecutar(ACTOR, Map.of("criterio", "BAJA_ADHERENCIA"), CTX).filas())
				.extracting(f -> f.get("caso_id")).containsExactly(3L);
		assertThatThrownBy(() -> herramienta(true).ejecutar(ACTOR, Map.of("criterio", "CUALQUIERA"), CTX))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void sin_casos_marcados_no_hay_filas_pero_si_el_resumen() {
		conPermiso(true);
		when(servicio.seguimiento(any(), eq(3L))).thenReturn(new Seguimiento(List.of(), true, HOY));

		ResultadoDeHerramienta r = herramienta(true).ejecutar(ACTOR, Map.of(), CTX);

		assertThat(r.filas()).isEmpty();
		assertThat(r.resumen()).containsEntry("casos_revisados", 0);
		assertThat(r.advertencias()).hasSize(2);
	}
}
