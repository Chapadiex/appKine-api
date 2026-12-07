package com.akine.person.infrastructure;

import com.akine.assistant.application.PeriodoDeLaPregunta;
import com.akine.assistant.spi.*;
import com.akine.organization.spi.*;
import com.akine.person.application.*;
import com.akine.resource.spi.*;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AutorizacionesParaElAgenteTest {
	private final PermissionEvaluator permisos = mock(PermissionEvaluator.class);
	private final AutorizacionService autorizaciones = mock(AutorizacionService.class);
	private final OrdenMedicaService ordenes = mock(OrdenMedicaService.class);
	private final CoberturaPacienteService coberturas = mock(CoberturaPacienteService.class);
	private final CatalogoDirectory catalogo = mock(CatalogoDirectory.class);
	private final AutorizacionesParaElAgente herramienta = new AutorizacionesParaElAgente(permisos, autorizaciones, ordenes, coberturas, catalogo);
	private final ActorDelAsistente actor = new ActorDelAsistente(11, false, 7L, 3L, "ADMINISTRATIVO");
	private final ContextoDeConsulta ctx = new ContextoDeConsulta(LocalDate.of(2026, 12, 5), ZoneId.of("America/Argentina/Cordoba"), null);

	private void conceder() { when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("CONSULTORIO", false)); }
	private AutorizacionView autorizacion(boolean vigente) {
		var a = mock(AutorizacionView.class);
		when(a.vigente()).thenReturn(vigente);
		when(a.estado()).thenReturn("ACTIVA");
		when(a.estadoAutorizacion()).thenReturn("APROBADA");
		when(a.practicaId()).thenReturn(52L);
		when(a.coberturaId()).thenReturn(23L);
		when(a.cantidadAutorizada()).thenReturn(8);
		when(a.cantidadConsumida()).thenReturn(3);
		when(a.saldo()).thenReturn(5);
		when(a.vigenciaDesde()).thenReturn(LocalDate.of(2026, 12, 1));
		return a;
	}
	@Test void deniega_antes_de_leer_y_restringe_alcance_propio() {
		when(permisos.evaluate(any())).thenReturn(PermissionDecision.rechazada(DenialKind.NO_PERMISSION), PermissionDecision.concedida("ACTIVIDAD_PROPIA", false));
		assertThat(herramienta.ejecutar(actor, Map.of("persona_id", 19), ctx).sinPermiso()).isTrue();
		assertThat(herramienta.ejecutar(actor, Map.of("persona_id", 19), ctx).sinPermiso()).isTrue();
		verifyNoInteractions(autorizaciones, ordenes, coberturas, catalogo);
	}
	@Test void filtra_vigencia_y_tipo_con_fecha_local_y_saldo() {
		conceder();
		var c = mock(CoberturaView.class);
		when(c.id()).thenReturn(23L);
		when(c.financiadorNombre()).thenReturn("Cobertura Ejemplo");
		when(c.planNombre()).thenReturn("Plan Azul");
		when(coberturas.listar(any(), eq(19L), any(), eq(ctx.hoy()))).thenReturn(List.of(c));
		var vigente = autorizacion(true);
		var vencida = autorizacion(false);
		when(autorizaciones.listar(any(), eq(19L), any(), eq(ctx.hoy()))).thenReturn(List.of(vigente, vencida));
		var r = herramienta.ejecutar(actor, Map.of("persona_id", 19, "tipo", "autorizacion"), ctx);
		assertThat(r.filas()).singleElement().satisfies(f -> assertThat(f).containsEntry("financiador", "Cobertura Ejemplo").containsEntry("plan", "Plan Azul")
				.containsEntry("saldo", 5).containsEntry("cantidad_consumida", 3).containsEntry("vigencia_desde", "2026-12-01"));
		assertThat(r.advertencias()).contains("Hay 1 documentos no vigentes o inactivos que no se muestran.").anyMatch(a -> a.contains("vigentes=false"));
		assertThat(r.filas().getFirst()).containsEntry("persona_id", 19L);
		assertThat(r.enlace()).isEqualTo("/pacientes/19/autorizaciones");
		// Es el estado actual, no un rango: declarar periodo haria que el agente descarte el resultado.
		assertThat(r.advertencias()).noneMatch(a -> a.startsWith("Período consultado:"));
		verifyNoInteractions(ordenes);
		assertThat(herramienta.ejecutar(actor, Map.of("persona_id", 19, "vigentes", false, "tipo", "autorizacion"), ctx).filas()).hasSize(2);
	}
	@Test void declara_la_vigencia_y_un_rango_futuro_o_amplio_no_descarta_las_filas() {
		conceder();
		var vigente = autorizacion(true);
		when(autorizaciones.listar(any(), eq(19L), any(), eq(ctx.hoy()))).thenReturn(List.of(vigente));
		Map<String, Object> entrada = Map.of("persona_id", 19, "tipo", "autorizacion");
		var r = herramienta.ejecutar(actor, entrada, ctx);
		assertThat(r.advertencias()).contains("Datos vigentes al 2026-12-05.");
		assertThat(r.advertencias()).map(PeriodoDeLaPregunta::vigencia).contains(ctx.hoy());
		for (String pregunta : List.of("Juan viene mañana, ¿tiene autorización?", "¿qué autorizaciones tuvo este mes?"))
			assertThat(PeriodoDeLaPregunta.cobertura(pregunta, entrada, r, ctx.hoy()).descartaLasFilas()).as(pregunta).isFalse();
	}
	@Test void ordenes_y_vacio() {
		conceder();
		var o = mock(OrdenView.class);
		when(o.vigente()).thenReturn(true);
		when(o.estado()).thenReturn("ACTIVA");
		when(o.sesionesPrescriptas()).thenReturn(10);
		when(o.sesionesConsumidas()).thenReturn(3);
		when(o.situacion()).thenReturn("PENDIENTE");
		when(ordenes.listar(any(), eq(19L), any(), eq(ctx.hoy()))).thenReturn(List.of(o), List.of());
		var entrada = Map.<String,Object>of("persona_id", 19, "tipo", "orden");
		assertThat(herramienta.ejecutar(actor, entrada, ctx).filas()).singleElement().satisfies(f -> assertThat(f).containsEntry("sesiones_prescriptas", 10).containsEntry("saldo", 7).containsEntry("persona_id", 19L).doesNotContainKey("cantidad_autorizada"));
		assertThat(herramienta.ejecutar(actor, entrada, ctx).filas()).isEmpty();
		verifyNoInteractions(autorizaciones);
	}
	@Test void trunca_con_total_real() {
		conceder();
		var vigente = autorizacion(true);
		when(autorizaciones.listar(any(), eq(19L), any(), eq(ctx.hoy()))).thenReturn(Collections.nCopies(31, vigente));
		var r = herramienta.ejecutar(actor, Map.of("persona_id", 19, "tipo", "autorizacion"), ctx);
		assertThat(r.filas()).hasSize(30);
		assertThat(r.advertencias()).hasSize(2).first().asString().contains("31").contains("30");
	}
	@Test void una_pregunta_por_el_tope_del_plan_se_redirige_al_arancel() {
		conceder();
		var tope = new ContextoDeConsulta(LocalDate.of(2026, 12, 5), ZoneId.of("America/Argentina/Cordoba"), null, "¿María López ya llegó al tope de sesiones del mes?");
		assertThat(herramienta.ejecutar(actor, Map.of("persona_id", 19), tope).advertencias())
				.contains(ResultadoDeHerramienta.REDIRIGE + "arancel_vigente.");
		var orden = new ContextoDeConsulta(LocalDate.of(2026, 12, 5), ZoneId.of("America/Argentina/Cordoba"), null, "¿cuántas sesiones le quedan de la orden?");
		assertThat(herramienta.ejecutar(actor, Map.of("persona_id", 19), orden).advertencias())
				.noneMatch(a -> a.startsWith(ResultadoDeHerramienta.REDIRIGE));
	}
}
