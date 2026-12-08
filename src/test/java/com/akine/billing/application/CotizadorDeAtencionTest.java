package com.akine.billing.application;

import com.akine.billing.domain.port.ObligacionRepositoryPort;
import com.akine.contracting.spi.ArancelCongelado;
import com.akine.contracting.spi.ArancelDirectory;
import com.akine.contracting.spi.CoberturaDePractica;
import com.akine.contracting.spi.CoberturaPorReglasDirectory;
import com.akine.contracting.spi.CoberturaResuelta;
import com.akine.contracting.spi.ReglaDeCobertura;
import com.akine.contracting.spi.ResolutorDeCobertura;
import com.akine.contracting.spi.TipoDeCobertura;
import com.akine.offering.spi.OfertaDirectory;
import com.akine.offering.spi.OfertaSnapshot;
import com.akine.offering.spi.PrecioDeOferta;
import com.akine.organization.spi.ConsultorioDirectory;
import com.akine.person.spi.CoberturaAplicable;
import com.akine.person.spi.CoberturasAplicablesDirectory;
import com.akine.person.spi.ReferenciaCongelada;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * V83: la cotizacion cobra la practica que recibe (la del turno), con su arancel y la regla de la
 * obra social; sin arancel no hay cubierta.
 */
@DisplayName("Cotizacion de la practica del turno")
class CotizadorDeAtencionTest {

	private static final long ORG = 7L;
	private static final long SEDE = 20L;
	private static final long PERSONA = 1204L;
	private static final long OFERTA = 42L;
	private static final long FINANCIADOR = 31L;
	private static final long PLAN = 4L;
	private static final long COBERTURA = 310L;
	private static final long KINE = 55L;
	private static final long DE_LA_OFERTA = 99L;
	private static final LocalDate DIA = LocalDate.of(2026, 12, 7);

	private final ObligacionRepositoryPort obligaciones = mock(ObligacionRepositoryPort.class);
	private final CoberturasAplicablesDirectory coberturas = mock(CoberturasAplicablesDirectory.class);
	private final ArancelDirectory aranceles = mock(ArancelDirectory.class);
	private final OfertaDirectory ofertas = mock(OfertaDirectory.class);
	private final CoberturaPorReglasDirectory reglas = mock(CoberturaPorReglasDirectory.class);

	private final CotizadorDeAtencion cotizador = new CotizadorDeAtencion(obligaciones, coberturas,
			aranceles, mock(ConsultorioDirectory.class), ofertas, reglas);

	@BeforeEach
	void base() {
		given(ofertas.find(ORG, SEDE, OFERTA)).willReturn(Optional.of(new OfertaSnapshot(OFERTA, ORG,
				SEDE, null, "Kinesiologia", 45, 1, false, true, false, false, true,
				LocalDate.of(2026, 1, 1), null, true, DE_LA_OFERTA)));
		given(ofertas.precioVigenteEl(ORG, SEDE, OFERTA, DIA)).willReturn(Optional.of(
				new PrecioDeOferta(OFERTA, new BigDecimal("12000.00"), "ARS", true)));
		given(coberturas.aplicables(anyLong(), anyLong(), anyLong(), anyLong(), any(), any()))
				.willReturn(List.of(new CoberturaAplicable(COBERTURA, true,
						new ReferenciaCongelada(FINANCIADOR, "Obra social", PLAN, "Plan 210"),
						null, false, LocalDate.of(2026, 1, 1))));
	}

	@Test
	@DisplayName("cobra la practica recibida: arancel 20.000, regla 80 % -> obra social 16.000, coseguro 4.000")
	void cobra_la_practica_recibida_con_la_regla_de_la_obra_social() {
		BigDecimal arancel = new BigDecimal("20000.00");
		given(reglas.resolver(ORG, null, null, KINE, SEDE, DIA)).willReturn(Optional.of(
				new CoberturaDePractica(KINE, "ARS", 0L, ResolutorDeCobertura.particular(arancel))));
		ReglaDeCobertura ochenta = new ReglaDeCobertura(900L, null, null, null,
				TipoDeCobertura.PORCENTAJE, new BigDecimal("80"), LocalDate.of(2026, 1, 1), null);
		CoberturaResuelta resuelta = ResolutorDeCobertura.conRegla(ochenta, arancel);
		given(aranceles.congelar(ORG, SEDE, FINANCIADOR, PLAN, KINE, OFERTA, DIA))
				.willReturn(Optional.of(new ArancelCongelado(null, null, null, null, FINANCIADOR,
						PLAN, KINE, null, resuelta.arancel(), resuelta.pagaFinanciador(),
						resuelta.coseguro(), "ARS", false, false, false, DIA, Instant.EPOCH, 900L)));

		Cotizacion cotizacion = cotizador.cotizarPractica(ORG, SEDE, PERSONA, OFERTA, null, DIA, KINE);

		assertThat(cotizacion.condicion()).isEqualTo(Cotizacion.COBERTURA);
		assertThat(cotizacion.precioParticular()).isEqualByComparingTo("20000.00");
		assertThat(cotizacion.importeFinanciador()).isEqualTo(new BigDecimal("16000.00"));
		assertThat(cotizacion.coseguro()).isEqualTo(new BigDecimal("4000.00"));
		assertThat(cotizacion.aCobrarAlPaciente()).isEqualTo(new BigDecimal("4000.00"));
		// La practica que se cotiza es la recibida, no la que declara la oferta.
		verify(coberturas).aplicables(ORG, SEDE, PERSONA, KINE, OFERTA, DIA);
		verify(aranceles, never()).congelar(anyLong(), anyLong(), anyLong(), anyLong(),
				eq(DE_LA_OFERTA), any(), any());
	}

	@Test
	@DisplayName("practica sin arancel: no tiene cubierta y va como particular sin importe")
	void practica_sin_arancel_no_tiene_cubierta() {
		given(reglas.resolver(anyLong(), any(), any(), anyLong(), any(), any()))
				.willReturn(Optional.empty());
		given(aranceles.congelar(anyLong(), anyLong(), anyLong(), anyLong(), anyLong(), any(), any()))
				.willReturn(Optional.empty());

		CotizadorDeAtencion.Resolucion resolucion = cotizador.resolver(ORG, SEDE, PERSONA, OFERTA,
				KINE, null, DIA, (cobertura, practica) -> aranceles.congelar(ORG, SEDE,
						FINANCIADOR, PLAN, practica, OFERTA, DIA));
		Cotizacion cotizacion = cotizador.cotizarPractica(ORG, SEDE, PERSONA, OFERTA, null, DIA, KINE);

		assertThat(resolucion.cubierta()).isEmpty();
		assertThat(cotizador.arancelParticular(ORG, SEDE, KINE, DIA)).isEmpty();
		assertThat(cotizacion.condicion()).isEqualTo(Cotizacion.PARTICULAR);
		assertThat(cotizacion.precioParticular()).isNull();
		assertThat(cotizacion.aCobrarAlPaciente()).isNull();
		assertThat(cotizacion.pasos()).anyMatch(p -> p.contains("no tiene arancel cargado"));
	}
}
