package com.akine.organization.application;

import com.akine.organization.domain.Organization;
import com.akine.organization.domain.exception.IaNoIncluidaException;
import com.akine.organization.domain.port.ContratacionRepositoryPort;
import com.akine.organization.domain.port.IaConsumoRepositoryPort;
import com.akine.organization.domain.port.IaConsumoRepositoryPort.FilaMensual;
import com.akine.organization.domain.port.IaConsumoRepositoryPort.Total;
import com.akine.organization.domain.port.IaCredencialRepositoryPort;
import com.akine.organization.domain.port.IaCupoRepositoryPort;
import com.akine.organization.domain.port.IaCupoRepositoryPort.Tramo;
import com.akine.organization.domain.port.OrganizationRepositoryPort;
import com.akine.organization.spi.Adicional;
import com.akine.organization.spi.IaCupoAgotadoException;
import com.akine.organization.spi.NivelIa;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Corte al 100 %, aviso al 80 %, proyecciones, cuenta propia sin cupo, historial y pantalla de consumo. */
class IaConsumoServiceTest {

	private static final long ORG = 7L;
	private static final Instant AHORA = Instant.parse("2026-12-11T00:00:00Z"); // 10 dias transcurridos
	private final IaConsumoRepositoryPort consumo = mock(IaConsumoRepositoryPort.class);
	private final IaCupoRepositoryPort cupos = mock(IaCupoRepositoryPort.class);
	private final ContratacionRepositoryPort contratacion = mock(ContratacionRepositoryPort.class);
	private final IaCredencialRepositoryPort credenciales = mock(IaCredencialRepositoryPort.class);
	private final OrganizationRepositoryPort organizaciones = mock(OrganizationRepositoryPort.class);
	private final AuditTrail auditTrail = mock(AuditTrail.class);
	private final IaProperties propiedades = new IaProperties(Map.of(), new BigDecimal("20"), 80, null, null);
	private final IaConsumoService servicio = new IaConsumoService(consumo, cupos, contratacion, credenciales,
			organizaciones, auditTrail, propiedades, Clock.fixed(AHORA, ZoneOffset.UTC));

	private void gastado(String usd, long consultas) {
		when(consumo.totales(anyCollection(), eq(LocalDate.of(2026, 12, 1)), eq(LocalDate.of(2027, 1, 1))))
				.thenReturn(Map.of(ORG, new Total(consultas, new BigDecimal(usd), false)));
	}

	private void cupo(String usd) {
		when(cupos.vigenteEn(eq(ORG), any())).thenReturn(Optional.of(new Tramo(new BigDecimal(usd), AHORA.minusSeconds(99))));
	}

	@Test
	void al_llegar_al_cupo_la_llamada_se_corta_y_por_debajo_pasa() {
		cupo("20");
		gastado("19.999999", 500);
		servicio.exigirDisponible(ORG);

		gastado("20", 500);
		assertThatThrownBy(() -> servicio.exigirDisponible(ORG)).isInstanceOf(IaCupoAgotadoException.class);

		gastado("35", 800);
		assertThatThrownBy(() -> servicio.exigirDisponible(ORG)).isInstanceOf(IaCupoAgotadoException.class);
	}

	@Test
	void sin_cupo_propio_rige_el_del_despliegue_y_un_mes_sin_consumo_siempre_pasa() {
		when(cupos.vigenteEn(eq(ORG), any())).thenReturn(Optional.empty());
		when(consumo.totales(anyCollection(), any(), any())).thenReturn(Map.of());

		servicio.exigirDisponible(ORG);

		gastado("20.01", 10);
		assertThatThrownBy(() -> servicio.exigirDisponible(ORG)).isInstanceOf(IaCupoAgotadoException.class);
	}

	@Test
	void el_aviso_salta_al_80_por_ciento_y_proyecta_consultas_y_fecha_al_ritmo_del_mes() {
		cupo("20");
		gastado("16", 80); // 80 %, promedio 0,20 por consulta, 1,6 por dia
		var c = servicio.mesEnCurso(ORG, NivelIa.INTEGRADA);

		assertThat(c.porcentajeDelCupo()).isEqualByComparingTo("80.0");
		assertThat(c.superoAviso()).isTrue();
		assertThat(c.agotado()).isFalse();
		assertThat(c.consultasRestantesEstimadas()).isEqualTo(20); // 4 / 0,20
		assertThat(c.fechaEstimadaDeAgotamiento()).isEqualTo(LocalDate.of(2026, 12, 13)); // 20 / 1,6 = 12,5 dias

		gastado("15.9", 80);
		assertThat(servicio.mesEnCurso(ORG, NivelIa.INTEGRADA).superoAviso()).isFalse();
	}

	@Test
	void si_no_se_termina_en_el_mes_no_hay_fecha_y_agotado_deja_cero_restantes() {
		cupo("20");
		gastado("1", 10); // 0,1 por dia: 200 dias
		assertThat(servicio.mesEnCurso(ORG, NivelIa.INTEGRADA).fechaEstimadaDeAgotamiento()).isNull();

		gastado("20", 100);
		var c = servicio.mesEnCurso(ORG, NivelIa.INTEGRADA);
		assertThat(c.agotado()).isTrue();
		assertThat(c.consultasRestantesEstimadas()).isZero();
		assertThat(c.fechaEstimadaDeAgotamiento()).isNull();
	}

	@Test
	void con_cuenta_propia_hay_estimado_pero_ni_cupo_ni_aviso_ni_oficial_y_no_se_consulta_el_cupo() {
		gastado("42.5", 300);

		var c = servicio.mesEnCurso(ORG, NivelIa.PROPIA);

		assertThat(c.costoEstimadoUsd()).isEqualByComparingTo("42.5");
		assertThat(c.consultas()).isEqualTo(300);
		assertThat(c.cupoUsd()).isNull();
		assertThat(c.porcentajeDelCupo()).isNull();
		assertThat(c.superoAviso()).isFalse();
		assertThat(c.agotado()).isFalse();
		assertThat(c.consultasRestantesEstimadas()).isNull();
		verify(cupos, never()).vigenteEn(anyLong(), any());
	}

	@Test
	void fijar_el_cupo_agrega_un_tramo_auditado_solo_con_ia_incluida() {
		Organization org = mock(Organization.class);
		when(org.getId()).thenReturn(ORG);
		when(organizaciones.findById(ORG)).thenReturn(Optional.of(org));
		when(contratacion.adicionalesDe(ORG)).thenReturn(Set.of(Adicional.IA));
		cupo("20");
		gastado("0", 0);

		servicio.fijarCupo(ORG, 99L, new BigDecimal("30"));

		verify(cupos).fijar(eq(ORG), eq(new BigDecimal("30.00")), eq(AHORA), eq(99L), eq(AHORA));
		var auditado = ArgumentCaptor.forClass(AuditEntry.class);
		verify(auditTrail).record(auditado.capture());
		assertThat(auditado.getValue().eventType()).isEqualTo("ORGANIZATION_IA_PLATAFORMA_CUPO_FIJADO");
		assertThat(auditado.getValue().details()).containsEntry("cupoAnteriorUsd", "20").containsEntry("cupoUsd", "30.00");

		when(contratacion.adicionalesDe(ORG)).thenReturn(Set.of(Adicional.IA_PROPIA));
		assertThatThrownBy(() -> servicio.fijarCupo(ORG, 99L, new BigDecimal("30"))).isInstanceOf(IaNoIncluidaException.class);
	}

	@Test
	void el_historial_agrupa_por_mes_con_el_cupo_que_regia_al_terminar_y_pagina() {
		when(contratacion.adicionalesDe(ORG)).thenReturn(Set.of(Adicional.IA));
		when(consumo.historial(ORG)).thenReturn(List.of(
				new FilaMensual(YearMonth.of(2026, 12), "claude-sonnet-5-5", 10, new BigDecimal("6")),
				new FilaMensual(YearMonth.of(2026, 12), "claude-haiku-5-5", 30, new BigDecimal("2")),
				new FilaMensual(YearMonth.of(2026, 11), "claude-sonnet-5-5", 5, new BigDecimal("5"))));
		when(consumo.oficialPorMes(ORG)).thenReturn(Map.of(YearMonth.of(2026, 11), new BigDecimal("5.2")));
		// 20 hasta el 15/12; 40 desde entonces: noviembre cierra con 20 y diciembre con 40.
		when(cupos.historia(ORG)).thenReturn(List.of(new Tramo(new BigDecimal("40"), Instant.parse("2026-12-15T00:00:00Z")),
				new Tramo(new BigDecimal("20"), Instant.parse("2026-10-01T00:00:00Z"))));

		var pagina = servicio.historial(ORG, 0, 12);

		assertThat(pagina.total()).isEqualTo(2);
		var dic = pagina.meses().get(0);
		assertThat(dic.mes()).isEqualTo(YearMonth.of(2026, 12));
		assertThat(dic.consultas()).isEqualTo(40);
		assertThat(dic.costoEstimadoUsd()).isEqualByComparingTo("8");
		assertThat(dic.cupoUsd()).isEqualByComparingTo("40");
		assertThat(dic.porcentajeDelCupo()).isEqualByComparingTo("20.0");
		assertThat(dic.modelos()).hasSize(2);
		var nov = pagina.meses().get(1);
		assertThat(nov.cupoUsd()).isEqualByComparingTo("20");
		assertThat(nov.costoOficialUsd()).isEqualByComparingTo("5.2");
		assertThat(nov.porcentajeDelCupo()).isEqualByComparingTo("25.0");

		assertThat(servicio.historial(ORG, 1, 1).meses()).singleElement().extracting(m -> m.mes())
				.isEqualTo(YearMonth.of(2026, 11));
	}

	@Test
	void el_historial_de_un_centro_de_cuenta_propia_no_se_ve() {
		when(contratacion.adicionalesDe(ORG)).thenReturn(Set.of(Adicional.IA_PROPIA));

		assertThatThrownBy(() -> servicio.historial(ORG, 0, 12)).isInstanceOf(IaNoIncluidaException.class);
		verify(consumo, never()).historial(anyLong());
	}

	@Test
	void la_pantalla_trae_solo_los_de_ia_incluida_con_su_estado_y_totales() {
		long a = 1, b = 2, c = 3, propia = 4;
		when(contratacion.centrosCon(null, null, null, NivelIa.INTEGRADA)).thenReturn(Set.of(a, b, c));
		when(consumo.totales(anyCollection(), eq(LocalDate.of(2026, 12, 1)), eq(LocalDate.of(2027, 1, 1)))).thenReturn(Map.of(
				a, new Total(10, new BigDecimal("4"), false), b, new Total(90, new BigDecimal("17"), false),
				c, new Total(120, new BigDecimal("25"), false)));
		when(consumo.oficialDelPeriodo(anyCollection(), any(), any())).thenReturn(Map.of(b, new BigDecimal("17.5")));
		when(credenciales.conCredencialDePlataforma(anyCollection())).thenReturn(Set.of(a, b, c));
		when(cupos.vigenteEn(anyLong(), any())).thenReturn(Optional.empty());
		Organization uno = mock(Organization.class), dos = mock(Organization.class), tres = mock(Organization.class);
		when(uno.getId()).thenReturn(a); when(uno.getName()).thenReturn("Uno");
		when(dos.getId()).thenReturn(b); when(dos.getName()).thenReturn("Dos");
		when(tres.getId()).thenReturn(c); when(tres.getName()).thenReturn("Tres");
		when(organizaciones.findAllById(anyCollection())).thenReturn(List.of(uno, dos, tres));

		var p = servicio.pantalla(YearMonth.of(2026, 12));

		assertThat(p.clientes()).extracting(x -> x.organizationId()).containsExactly(c, b, a).doesNotContain(propia);
		assertThat(p.clientes()).extracting(x -> x.estado().name())
				.containsExactly("CUPO_AGOTADO", "CERCA_DEL_CUPO", "ACTIVO");
		assertThat(p.consultas()).isEqualTo(220);
		assertThat(p.costoEstimadoUsd()).isEqualByComparingTo("46");
		assertThat(p.costoOficialUsd()).isEqualByComparingTo("17.5");
		assertThat(p.cupoUsd()).isEqualByComparingTo("60");
	}

	@Test
	void sin_clave_de_plataforma_el_estado_es_falta_la_clave() {
		when(contratacion.centrosCon(null, null, null, NivelIa.INTEGRADA)).thenReturn(Set.of(1L));
		when(consumo.totales(anyCollection(), any(), any())).thenReturn(Map.of());
		when(consumo.oficialDelPeriodo(anyCollection(), any(), any())).thenReturn(Map.of());
		when(credenciales.conCredencialDePlataforma(anyCollection())).thenReturn(Set.of());
		when(cupos.vigenteEn(anyLong(), any())).thenReturn(Optional.empty());
		when(organizaciones.findAllById(anyCollection())).thenReturn(List.of());

		assertThat(servicio.pantalla(YearMonth.of(2026, 12)).clientes()).singleElement()
				.satisfies(x -> assertThat(x.estado()).isEqualTo(IaConsumoService.EstadoDeCliente.FALTA_LA_CLAVE));
	}
}
