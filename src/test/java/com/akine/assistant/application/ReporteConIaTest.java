package com.akine.assistant.application;

import com.akine.assistant.application.ReporteConIa.Filtros;
import com.akine.assistant.domain.AsistenteAjustes;
import com.akine.assistant.domain.exception.AsistenteDeshabilitadoException;
import com.akine.assistant.spi.ActorDelAsistente;
import com.akine.organization.spi.ConsultorioDirectory;
import com.akine.organization.spi.ConsultorioSnapshot;
import com.akine.organization.spi.FuncionIa;
import com.akine.organization.spi.FuncionesIaDelCentro;
import com.akine.organization.spi.PermissionGuard;
import com.akine.organization.spi.PermissionQuery;
import com.akine.platform.spi.modelo.agente.LlamadaAHerramienta;
import com.akine.platform.spi.modelo.agente.ProveedorDeAgente;
import com.akine.platform.spi.modelo.agente.TurnoDelAgente;
import com.akine.reporting.spi.ReporteCode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.access.AccessDeniedException;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ReporteConIaTest {

	private static final ZoneId ZONA = ZoneId.of("America/Argentina/Cordoba");
	private static final LocalDate HOY = LocalDate.of(2026, 12, 9);
	private static final ActorDelAsistente ACTOR = new ActorDelAsistente(11L, false, 7L, 3L, "ADMINISTRATIVO");

	// --- catalogo ---

	@Test
	void el_catalogo_tiene_los_mismos_codigos_y_el_mismo_orden_que_ReporteCode() {
		assertThat(List.copyOf(ReporteConIa.REPORTES.keySet()))
				.isEqualTo(Arrays.stream(ReporteCode.values()).map(Enum::name).toList());
	}

	// --- periodoPorReglas ---

	@Test
	void ultimos_5_dias_son_hoy_menos_4_hasta_hoy() {
		assertThat(ReporteConIa.periodoPorReglas("Turnos de los últimos 5 días", HOY))
				.containsExactly(HOY.minusDays(4), HOY);
	}

	@Test
	void ultimas_2_semanas() {
		assertThat(ReporteConIa.periodoPorReglas("cobros de las últimas 2 semanas", HOY))
				.containsExactly(HOY.minusWeeks(2).plusDays(1), HOY);
	}

	@Test
	void ultimos_3_meses() {
		assertThat(ReporteConIa.periodoPorReglas("lo cobrado en los últimos 3 meses", HOY))
				.containsExactly(HOY.minusMonths(3).plusDays(1), HOY);
	}

	@Test
	void este_año_va_del_1_de_enero_a_hoy() {
		assertThat(ReporteConIa.periodoPorReglas("economico de este año", HOY))
				.containsExactly(LocalDate.of(2026, 1, 1), HOY);
	}

	@Test
	void año_pasado_es_el_año_entero_anterior() {
		assertThat(ReporteConIa.periodoPorReglas("turnos del año pasado", HOY))
				.containsExactly(LocalDate.of(2025, 1, 1), LocalDate.of(2025, 12, 31));
	}

	@Test
	void del_2025_es_el_año_entero() {
		assertThat(ReporteConIa.periodoPorReglas("turnos del 2025", HOY))
				.containsExactly(LocalDate.of(2025, 1, 1), LocalDate.of(2025, 12, 31));
	}

	@Test
	void una_fecha_completa_no_es_un_año_entero() {
		assertThat(ReporteConIa.periodoPorReglas("turnos del 2025-03-01", HOY)).isNull();
	}

	@Test
	void mes_pasado_lo_resuelve_PeriodoDeLaPregunta() {
		assertThat(ReporteConIa.periodoPorReglas("turnos del mes pasado", HOY))
				.containsExactly(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30));
	}

	@Test
	void del_1_al_15_de_noviembre_es_el_rango_y_no_el_dia_15() {
		assertThat(ReporteConIa.periodoPorReglas("turnos del 1 al 15 de noviembre", HOY))
				.containsExactly(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 15));
	}

	@Test
	void desde_un_mes_hasta_otro_con_anio() {
		assertThat(ReporteConIa.periodoPorReglas("cobros desde el 3 de octubre hasta el 2 de noviembre de 2025", HOY))
				.containsExactly(LocalDate.of(2025, 10, 3), LocalDate.of(2025, 11, 2));
	}

	@Test
	void un_rango_que_las_reglas_no_leen_lo_decide_el_modelo() {
		assertThat(ReporteConIa.periodoPorReglas("turnos del 1/11 al 15/11", HOY)).isNull();
	}

	@Test
	void un_dia_suelto_sigue_saliendo_de_PeriodoDeLaPregunta() {
		assertThat(ReporteConIa.periodoPorReglas("operativo del 15 de noviembre", HOY))
				.containsExactly(LocalDate.of(2026, 11, 15), LocalDate.of(2026, 11, 15));
	}

	@Test
	void sin_periodo_devuelve_null() {
		assertThat(ReporteConIa.periodoPorReglas("el reporte de turnos", HOY)).isNull();
	}

	// --- validar ---

	private static TurnoDelAgente llamada(String json) {
		return new TurnoDelAgente(null, List.of(new LlamadaAHerramienta("1", ReporteConIa.HERRAMIENTA, json)),
				null, null);
	}

	private static String json(String codigo, String desde, String hasta) {
		return "{\"codigo\":\"" + codigo + "\",\"desde\":\"" + desde + "\",\"hasta\":\"" + hasta
				+ "\",\"entendido\":\"Turnos de la semana.\"}";
	}

	@Test
	void sin_llamada_a_la_herramienta_devuelve_el_texto_del_modelo() {
		Filtros f = ReporteConIa.validar(new TurnoDelAgente("  Puedo mostrar turnos.  ", List.of(), null, null),
				null);

		assertThat(f.reporte()).isNull();
		assertThat(f.desde()).isNull();
		assertThat(f.entendido()).isEqualTo("Puedo mostrar turnos.");
	}

	@Test
	void codigo_fuera_del_catalogo_no_se_entiende() {
		Filtros f = ReporteConIa.validar(llamada(json("PACIENTES", "2026-12-01", "2026-12-09")), null);

		assertThat(f.reporte()).isNull();
		assertThat(f.entendido()).contains("No encontré un reporte");
	}

	@Test
	void fechas_invalidas_no_se_entienden() {
		Filtros f = ReporteConIa.validar(llamada(json("TURNOS", "ayer", "2026-13-45")), null);

		assertThat(f.reporte()).isNull();
		assertThat(f.entendido()).contains("período");
	}

	@Test
	void hasta_anterior_a_desde_no_se_entiende() {
		Filtros f = ReporteConIa.validar(llamada(json("TURNOS", "2026-12-09", "2026-12-01")), null);

		assertThat(f.reporte()).isNull();
		assertThat(f.entendido()).contains("termina antes de empezar");
	}

	@Test
	void mas_de_366_dias_no_se_entiende_y_366_si() {
		Filtros largo = ReporteConIa.validar(llamada(json("TURNOS", "2025-01-01", "2026-01-02")), null);
		Filtros justo = ReporteConIa.validar(llamada(json("TURNOS", "2025-01-01", "2026-01-01")), null);

		assertThat(largo.reporte()).isNull();
		assertThat(largo.entendido()).contains("366");
		assertThat(justo.reporte()).isEqualTo("TURNOS");
	}

	@Test
	void el_periodo_por_reglas_reemplaza_las_fechas_del_modelo() {
		LocalDate[] reglas = {HOY.minusDays(4), HOY};

		Filtros f = ReporteConIa.validar(llamada(json("TURNOS", "2020-01-01", "2020-01-02")), reglas);

		assertThat(f.desde()).isEqualTo(HOY.minusDays(4));
		assertThat(f.hasta()).isEqualTo(HOY);
	}

	@Test
	void caso_feliz() {
		Filtros f = ReporteConIa.validar(llamada(json("turnos", "2026-12-01", "2026-12-09")), null);

		assertThat(f).isEqualTo(new Filtros("TURNOS", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 9),
				"Turnos de la semana."));
	}

	// --- interpretar ---

	private final PermissionGuard guard = mock(PermissionGuard.class);
	private final ConsultorioDirectory sedes = mock(ConsultorioDirectory.class);
	private final FuncionesIaDelCentro funciones = mock(FuncionesIaDelCentro.class);
	private final ProveedoresPorCentro proveedores = mock(ProveedoresPorCentro.class);
	private final AuditoriaDelAsistente auditoria = mock(AuditoriaDelAsistente.class);
	@SuppressWarnings("unchecked")
	private final ObjectProvider<com.akine.platform.spi.modelo.ObservadorDeConsumoDeIa> consumo =
			mock(ObjectProvider.class);
	private final Clock reloj = Clock.fixed(HOY.atTime(12, 0).atZone(ZONA).toInstant(), ZONA);

	private ReporteConIa servicio(boolean interruptor) {
		// AsistenteAjustes es un record final: se arma de verdad
		AsistenteAjustes a = new AsistenteAjustes(interruptor, Duration.ofSeconds(5));
		return new ReporteConIa(a, guard, sedes, funciones, proveedores, auditoria, consumo, reloj);
	}

	@Test
	void con_el_interruptor_apagado_no_llama_al_modelo() {
		assertThatThrownBy(() -> servicio(false).interpretar(ACTOR, 3L, "turnos"))
				.isInstanceOf(AsistenteDeshabilitadoException.class);

		verifyNoInteractions(proveedores);
	}

	@Test
	void con_la_funcion_de_ia_apagada_no_llama_al_modelo() {
		when(funciones.prendida(7L, FuncionIa.ASISTENTE)).thenReturn(false);

		assertThatThrownBy(() -> servicio(true).interpretar(ACTOR, 3L, "turnos"))
				.isInstanceOf(AsistenteDeshabilitadoException.class);

		verifyNoInteractions(proveedores);
	}

	@Test
	void sin_asistente_use_no_llama_al_modelo() {
		when(funciones.prendida(7L, FuncionIa.ASISTENTE)).thenReturn(true);
		doThrow(new AccessDeniedException("sin permiso")).when(guard).requirePermission(any(PermissionQuery.class));

		assertThatThrownBy(() -> servicio(true).interpretar(ACTOR, 3L, "turnos"))
				.isInstanceOf(AccessDeniedException.class);

		verifyNoInteractions(proveedores);
	}

	@Test
	void interpreta_con_el_modelo_y_audita_sin_el_texto() {
		when(funciones.prendida(7L, FuncionIa.ASISTENTE)).thenReturn(true);
		when(sedes.find(7L, 3L)).thenReturn(Optional.of(
				new ConsultorioSnapshot(3L, 7L, "Sede", ZONA.getId(), true)));
		ProveedorDeAgente modelo = mock(ProveedorDeAgente.class);
		when(modelo.nombre()).thenReturn("prueba");
		when(modelo.responder(any())).thenReturn(llamada(json("TURNOS", "2020-01-01", "2020-01-02")));
		when(proveedores.para(7L)).thenReturn(new ProveedoresDelAgente(modelo));

		Filtros f = servicio(true).interpretar(ACTOR, 3L, "turnos de los últimos 5 días");

		assertThat(f.reporte()).isEqualTo("TURNOS");
		assertThat(f.desde()).isEqualTo(HOY.minusDays(4));
		assertThat(f.hasta()).isEqualTo(HOY);
		verify(auditoria).registrar(org.mockito.ArgumentMatchers.eq(7L), org.mockito.ArgumentMatchers.eq(3L),
				org.mockito.ArgumentMatchers.eq(11L), any());
	}

}
