package com.akine.billing.infrastructure;

import com.akine.billing.application.AuditoriaDeObligacion;
import com.akine.billing.application.CotizadorDeAtencion;
import com.akine.billing.domain.ConceptoObligacion;
import com.akine.billing.domain.Obligacion;
import com.akine.billing.domain.Responsable;
import com.akine.billing.domain.exception.PracticaSinArancelException;
import com.akine.billing.domain.port.ObligacionRepositoryPort;
import com.akine.contracting.spi.ArancelCongelado;
import com.akine.contracting.spi.ArancelDirectory;
import com.akine.contracting.spi.CoberturaDePractica;
import com.akine.contracting.spi.CoberturaPorReglasDirectory;
import com.akine.contracting.spi.ResolutorDeCobertura;
import com.akine.encounter.spi.SesionCerrada;
import com.akine.offering.spi.OfertaDirectory;
import com.akine.organization.spi.ConsultorioDirectory;
import com.akine.organization.spi.ConsultorioSnapshot;
import com.akine.person.spi.CoberturaAplicable;
import com.akine.person.spi.CoberturasAplicablesDirectory;
import com.akine.person.spi.ReferenciaCongelada;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * El devengo al cerrar la sesion desde V83: se cobra la practica del turno, con el arancel de la
 * practica y la regla de la obra social; sin cobertura, particular por el arancel; una clase,
 * particular por el precio de la oferta grupal.
 *
 * <p>Lo que se mide es la DECISION: que filas y por cuanto. Que las filas pasen las CHECK y que el
 * cierre real las produzca lo miden los IT contra la base.
 */
@DisplayName("Devengo de la obligacion al cerrar la sesion")
class ObligacionDevengadorTest {

	private static final long ORG = 7L;
	private static final long SEDE = 20L;
	private static final long PERSONA = 1204L;
	private static final long SESION = 3312L;
	private static final long OFERTA = 42L;
	private static final long FINANCIADOR = 31L;
	private static final long PLAN = 4L;
	private static final long COBERTURA = 310L;
	private static final long KINE = 55L;
	private static final long CLASE = 640L;
	// 23:30 en Cordoba del 06/10 es 07/10 en UTC: el dia tiene que salir de la sede.
	private static final Instant CERRADA = Instant.parse("2026-10-07T02:30:00Z");
	private static final LocalDate DIA_LOCAL = LocalDate.of(2026, 10, 6);

	private final ObligacionRepositoryPort obligaciones = mock(ObligacionRepositoryPort.class);
	private final CoberturasAplicablesDirectory coberturas = mock(CoberturasAplicablesDirectory.class);
	private final ArancelDirectory aranceles = mock(ArancelDirectory.class);
	private final ConsultorioDirectory consultorios = mock(ConsultorioDirectory.class);
	private final CoberturaPorReglasDirectory reglas = mock(CoberturaPorReglasDirectory.class);

	private final ObligacionDevengador devengador = new ObligacionDevengador(
			obligaciones, aranceles, consultorios, mock(AuditoriaDeObligacion.class),
			new CotizadorDeAtencion(obligaciones, coberturas, aranceles, consultorios,
					mock(OfertaDirectory.class), reglas));

	@BeforeEach
	void base() {
		given(obligaciones.findDeLaSesion(SESION)).willReturn(List.of());
		given(obligaciones.save(any())).willAnswer(i -> i.getArgument(0));
		given(consultorios.find(ORG, SEDE)).willReturn(Optional.of(
				new ConsultorioSnapshot(SEDE, ORG, "Sede", "America/Argentina/Cordoba", true)));
		arancelDeLaPractica("20000.00");
	}

	@Test
	@DisplayName("con cobertura: financiador + coseguro de la regla, que suman el arancel")
	void financiador_y_coseguro() {
		cubre("20000.00", "16000.00", "4000.00");

		devengador.alCerrar(cierre(KINE, true));

		List<Obligacion> filas = guardadas(2);
		Obligacion financiador = filas.get(0);
		Obligacion coseguro = filas.get(1);
		assertThat(financiador.getConcepto()).isEqualTo(ConceptoObligacion.FINANCIADOR);
		assertThat(financiador.getFinanciadorId()).isEqualTo(FINANCIADOR);
		assertThat(financiador.getImporteOriginal()).isEqualByComparingTo("16000.00");
		assertThat(coseguro.getConcepto()).isEqualTo(ConceptoObligacion.COSEGURO);
		assertThat(coseguro.getResponsable()).isEqualTo(Responsable.PACIENTE);
		assertThat(coseguro.getImporteOriginal()).isEqualByComparingTo("4000.00");
		for (Obligacion fila : filas) {
			var snapshot = fila.getSnapshotDeConvenio().orElseThrow();
			assertThat(snapshot.importeTotal()).isEqualByComparingTo("20000.00");
			assertThat(snapshot.coberturaId()).isEqualTo(COBERTURA);
			assertThat(fila.getPracticaId()).isEqualTo(KINE);
			assertThat(fila.isAlertaPracticaNoHabilitada()).isFalse();
		}
	}

	@Test
	@DisplayName("el dia de la cobertura es el de la sede, no el de UTC")
	void dia_local_de_la_sede() {
		cubre("20000.00", "16000.00", "4000.00");

		devengador.alCerrar(cierre(KINE, true));

		verify(coberturas).aplicables(ORG, SEDE, PERSONA, KINE, OFERTA, DIA_LOCAL);
		verify(aranceles).congelar(ORG, SEDE, FINANCIADOR, PLAN, KINE, OFERTA, DIA_LOCAL);
	}

	@Test
	@DisplayName("cobertura total: solo la fila del financiador")
	void coseguro_cero() {
		cubre("20000.00", "20000.00", "0.00");
		devengador.alCerrar(cierre(KINE, true));
		assertThat(guardadas(1).get(0).getConcepto()).isEqualTo(ConceptoObligacion.FINANCIADOR);
	}

	@Test
	@DisplayName("sin cobertura aplicable: una particular por el arancel de la practica")
	void sin_cobertura_particular_por_el_arancel() {
		given(coberturas.aplicables(anyLong(), anyLong(), anyLong(), anyLong(), any(), any()))
				.willReturn(List.of());

		devengador.alCerrar(cierre(KINE, true));

		Obligacion particular = guardadas(1).get(0);
		assertThat(particular.getConcepto()).isEqualTo(ConceptoObligacion.PARTICULAR);
		// El precio de la oferta (12000) ya no manda: el particular es el arancel.
		assertThat(particular.getImporteOriginal()).isEqualByComparingTo("20000.00");
		assertThat(particular.getSnapshotDeConvenio()).isEmpty();
	}

	@Test
	@DisplayName("Particular por recepcion o la oferta sin obra social: particular, sin preguntar coberturas")
	void particular_sin_preguntar_coberturas() {
		devengador.alCerrar(new SesionCerrada(SESION, ORG, SEDE, PERSONA, OFERTA, 8, true, CERRADA,
				99L, new BigDecimal("12000.00"), "ARS", Set.of(), null, true, 600L, true, null, null,
				KINE));

		assertThat(guardadas(1).get(0).getImporteOriginal()).isEqualByComparingTo("20000.00");
		verifyNoInteractions(coberturas);
	}

	@Test
	@DisplayName("individual sin arancel de la practica: 409 practica-sin-arancel, antes y al devengar")
	void individual_sin_arancel_es_409_practica_sin_arancel() {
		given(reglas.resolver(anyLong(), any(), any(), anyLong(), any(), any()))
				.willReturn(Optional.empty());
		given(coberturas.aplicables(anyLong(), anyLong(), anyLong(), anyLong(), any(), any()))
				.willReturn(List.of());

		assertThatThrownBy(() -> devengador.exigePrecioParticular(cierre(KINE, true)))
				.isInstanceOfSatisfying(PracticaSinArancelException.class, e -> {
					assertThat(e.getPracticaId()).isEqualTo(KINE);
					assertThat(e.getDia()).isEqualTo(DIA_LOCAL);
				});
		assertThatThrownBy(() -> devengador.alCerrar(cierre(KINE, true)))
				.isInstanceOf(PracticaSinArancelException.class);
		verify(obligaciones, never()).save(any());
	}

	@Test
	@DisplayName("sesion de una clase: particular por el precio de la oferta, nunca obra social")
	void sesion_de_clase_devenga_particular() {
		SesionCerrada deClase = new SesionCerrada(SESION, ORG, SEDE, PERSONA, OFERTA, 8, true,
				CERRADA, 99L, new BigDecimal("6000.00"), "ARS", Set.of(), null, true, null, false,
				CLASE, COBERTURA, null);

		assertThat(devengador.exigePrecioParticular(deClase)).isFalse();
		devengador.alCerrar(deClase);

		Obligacion particular = guardadas(1).get(0);
		assertThat(particular.getConcepto()).isEqualTo(ConceptoObligacion.PARTICULAR);
		assertThat(particular.getImporteOriginal()).isEqualByComparingTo("6000.00");
		verifyNoInteractions(coberturas, reglas);
	}

	@Test
	@DisplayName("sesion de una clase sin precio: no devenga ni bloquea el cierre")
	void sesion_de_clase_sin_precio_no_devenga() {
		SesionCerrada deClase = new SesionCerrada(SESION, ORG, SEDE, PERSONA, OFERTA, 8, true,
				CERRADA, 99L, null, null, Set.of(), null, false, null, false, CLASE, null, null);

		assertThat(devengador.exigePrecioParticular(deClase)).isFalse();
		devengador.alCerrar(deClase);

		verify(obligaciones, never()).save(any());
	}

	@Test
	@DisplayName("la cobertura elegida en recepcion manda aunque no sea la principal")
	void la_cobertura_elegida_manda() {
		long secundaria = 311L;
		long otroFinanciador = 32L;
		long otroPlan = 5L;
		CoberturaAplicable deLaSecundaria = new CoberturaAplicable(secundaria, false,
				new ReferenciaCongelada(otroFinanciador, "Otra obra social", otroPlan, "Plan 2"),
				null, false, LocalDate.of(2026, 1, 1));
		given(coberturas.aplicables(ORG, SEDE, PERSONA, KINE, OFERTA, DIA_LOCAL))
				.willReturn(List.of(aplicable(), deLaSecundaria));
		given(aranceles.congelar(ORG, SEDE, otroFinanciador, otroPlan, KINE, OFERTA, DIA_LOCAL))
				.willReturn(Optional.of(arancel(otroFinanciador, otroPlan, "20000.00", "18000.00",
						"2000.00")));

		devengador.alCerrar(new SesionCerrada(SESION, ORG, SEDE, PERSONA, OFERTA, 8, true, CERRADA,
				99L, null, "ARS", Set.of(), null, true, 600L, false, null, secundaria, KINE));

		Obligacion financiador = guardadas(2).get(0);
		assertThat(financiador.getFinanciadorId()).isEqualTo(otroFinanciador);
		assertThat(financiador.getImporteOriginal()).isEqualByComparingTo("18000.00");
	}

	@Test
	@DisplayName("aplicable pero congelar no devuelve: particular por el arancel")
	void congelar_vacio_cae_a_particular() {
		given(coberturas.aplicables(anyLong(), anyLong(), anyLong(), anyLong(), any(), any()))
				.willReturn(List.of(aplicable()));

		devengador.alCerrar(cierre(KINE, true));

		assertThat(guardadas(1).get(0).getConcepto()).isEqualTo(ConceptoObligacion.PARTICULAR);
	}

	@Test
	@DisplayName("re-disparo: si la sesion ya tiene deuda no se devenga nada; sin asistencia, tampoco")
	void redisparo_y_sin_asistencia() {
		Obligacion previa = new Obligacion(ORG, SEDE, SESION, PERSONA, Responsable.PACIENTE,
				new BigDecimal("8500.00"), "ARS", OFERTA, "Sesion 8", CERRADA);
		given(obligaciones.findDeLaSesion(SESION)).willReturn(List.of(previa));
		devengador.alCerrar(cierre(KINE, true));

		devengador.alCerrar(new SesionCerrada(SESION, ORG, SEDE, PERSONA, OFERTA, 8, false, CERRADA,
				99L, null, "ARS", Set.of(), null, true, null, false, null, null, KINE));

		verify(obligaciones, never()).save(any());
		verifyNoInteractions(coberturas, aranceles);
	}

	@Test
	@DisplayName("con una sede que no resuelve, el dia se calcula en UTC")
	void sede_no_resuelve_usa_utc() {
		given(consultorios.find(ORG, SEDE)).willReturn(Optional.empty());

		devengador.alCerrar(cierre(KINE, true));

		verify(coberturas).aplicables(ORG, SEDE, PERSONA, KINE, OFERTA, LocalDate.of(2026, 10, 7));
	}

	// =================================================================================

	private SesionCerrada cierre(Long practicaId, boolean admiteObraSocial) {
		return new SesionCerrada(SESION, ORG, SEDE, PERSONA, OFERTA, 8, true, CERRADA, 99L,
				new BigDecimal("12000.00"), "ARS", Set.of(), null, admiteObraSocial, null, false,
				null, null, practicaId);
	}

	private void arancelDeLaPractica(String importe) {
		given(reglas.resolver(ORG, null, null, KINE, SEDE, DIA_LOCAL)).willReturn(Optional.of(
				new CoberturaDePractica(KINE, "ARS", 0L,
						ResolutorDeCobertura.particular(new BigDecimal(importe)))));
		given(reglas.resolver(ORG, null, null, KINE, SEDE, LocalDate.of(2026, 10, 7)))
				.willReturn(Optional.of(new CoberturaDePractica(KINE, "ARS", 0L,
						ResolutorDeCobertura.particular(new BigDecimal(importe)))));
	}

	private void cubre(String total, String financiador, String coseguro) {
		given(coberturas.aplicables(ORG, SEDE, PERSONA, KINE, OFERTA, DIA_LOCAL))
				.willReturn(List.of(aplicable()));
		given(aranceles.congelar(ORG, SEDE, FINANCIADOR, PLAN, KINE, OFERTA, DIA_LOCAL))
				.willReturn(Optional.of(arancel(FINANCIADOR, PLAN, total, financiador, coseguro)));
	}

	private static ArancelCongelado arancel(
			long financiador, long plan, String total, String paga, String coseguro) {
		return new ArancelCongelado(12L, "CONV-1", "Convenio sintetico", "POR_PRESTACION",
				financiador, plan, KINE, 77L, new BigDecimal(total), new BigDecimal(paga),
				new BigDecimal(coseguro), "ARS", true, false, true, DIA_LOCAL, CERRADA, 900L);
	}

	private List<Obligacion> guardadas(int cuantas) {
		ArgumentCaptor<Obligacion> captor = ArgumentCaptor.forClass(Obligacion.class);
		verify(obligaciones, times(cuantas)).save(captor.capture());
		return captor.getAllValues();
	}

	private static CoberturaAplicable aplicable() {
		return new CoberturaAplicable(COBERTURA, true,
				new ReferenciaCongelada(FINANCIADOR, "Obra social", PLAN, "Plan 210"),
				null, true, LocalDate.of(2026, 1, 1));
	}
}
