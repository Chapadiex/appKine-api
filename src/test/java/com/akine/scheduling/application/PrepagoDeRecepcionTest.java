package com.akine.scheduling.application;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.akine.offering.spi.OfertaDirectory;
import com.akine.offering.spi.PrecioDeOferta;
import com.akine.organization.spi.CobroPrevioDelCentro;
import com.akine.organization.spi.ModoCobroPrevio;
import com.akine.scheduling.domain.Recepcion;
import com.akine.scheduling.domain.Turno;
import com.akine.scheduling.spi.ImporteDeRecepcionProbe;
import com.akine.scheduling.spi.ImporteDeRecepcionProbe.ImporteDeRecepcion;
import com.akine.scheduling.spi.PrepagoDeTurnoProbe;
import com.akine.scheduling.spi.PrepagoDeTurnoProbe.PrepagoDeTurno;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** El cobro previo de una recepcion: el modo es del centro y con cobertura se cotiza (RQ-REC-02/04). */
@DisplayName("Cobro previo de la recepcion")
class PrepagoDeRecepcionTest {

	private static final long ORG = 1L;
	private static final long SEDE = 7L;
	private static final PrecioDeOferta PRECIO =
			new PrecioDeOferta(42L, new BigDecimal("8500.00"), "ARS", true, false);

	private final OfertaDirectory ofertas = mock(OfertaDirectory.class);
	private final PrepagoDeTurnoProbe prepagos = mock(PrepagoDeTurnoProbe.class);
	private final CobroPrevioDelCentro cobroPrevio = mock(CobroPrevioDelCentro.class);
	private final ImporteDeRecepcionProbe importes = mock(ImporteDeRecepcionProbe.class);
	private final PrepagoDeRecepcion prepago =
			new PrepagoDeRecepcion(ofertas, prepagos, cobroPrevio, importes);

	@BeforeEach
	void preparar() {
		given(prepagos.prepagosDe(eq(ORG), any())).willReturn(Map.of());
		given(ofertas.precioDe(ORG, SEDE, 42L)).willReturn(Optional.of(PRECIO));
	}

	@Test
	@DisplayName("APAGADO y con cobertura: no se exige, pero informa el coseguro (05/12/2026)")
	void apagado_informa_el_coseguro() {
		given(cobroPrevio.modo(ORG)).willReturn(ModoCobroPrevio.APAGADO);
		Turno turno = turno(301L);
		given(importes.conCobertura(ORG, SEDE, 128L, 42L, 412L, turno.getInicio()))
				.willReturn(Optional.of(new ImporteDeRecepcion(new BigDecimal("6000.00"), "ARS", false,
						new BigDecimal("24000.00"), new BigDecimal("18000.00"))));

		PrepagoView vista = prepago.de(ORG, SEDE, turno, conCobertura(turno));

		assertThat(vista.estado()).isEqualTo(PrepagoView.NO_EXIGIDO);
		assertThat(vista.importeSugerido()).isEqualByComparingTo("6000.00");
		assertThat(vista.importeTotal()).isEqualByComparingTo("24000.00");
		assertThat(vista.importeCobertura()).isEqualByComparingTo("18000.00");
		assertThat(vista.concepto()).isEqualTo(PrepagoView.COSEGURO);
		assertThat(vista.obligatorio()).isFalse();
	}

	@Test
	@DisplayName("APAGADO y antes de la llegada: no informa nada ni consulta precios")
	void apagado_antes_de_la_llegada() {
		given(cobroPrevio.modo(ORG)).willReturn(ModoCobroPrevio.APAGADO);
		Turno turno = turno(301L);

		Map<Long, PrepagoView> vistas = prepago.de(ORG, SEDE, List.of(turno), Map.of());

		assertThat(vistas.get(301L).estado()).isEqualTo(PrepagoView.NO_EXIGIDO);
		assertThat(vistas.get(301L).importeSugerido()).isNull();
		verifyNoInteractions(importes);
	}

	@Test
	@DisplayName("AVISO y particular: PENDIENTE con el precio del centro, sin obligar")
	void aviso_particular() {
		given(cobroPrevio.modo(ORG)).willReturn(ModoCobroPrevio.AVISO);
		Turno turno = turno(301L);

		PrepagoView vista = prepago.de(ORG, SEDE, turno, particular(turno));

		assertThat(vista.estado()).isEqualTo(PrepagoView.PENDIENTE);
		assertThat(vista.importeSugerido()).isEqualByComparingTo("8500.00");
		assertThat(vista.importeTotal()).isEqualByComparingTo("8500.00");
		assertThat(vista.importeCobertura()).isNull();
		assertThat(vista.concepto()).isEqualTo(PrepagoView.PARTICULAR);
		assertThat(vista.obligatorio()).isFalse();
	}

	@Test
	@DisplayName("0.240.0: PASO_A_ATENCION cierra la recepcion pero no la cuenta: sigue PENDIENTE")
	void paso_a_atencion_sigue_pendiente() {
		given(cobroPrevio.modo(ORG)).willReturn(ModoCobroPrevio.AVISO);
		Turno turno = turno(301L);
		var recepcion = particular(turno);
		recepcion.pasarAAtencion(9L, java.time.Instant.now());

		PrepagoView vista = prepago.de(ORG, SEDE, turno, recepcion);

		assertThat(vista.estado()).isEqualTo(PrepagoView.PENDIENTE);
		assertThat(vista.importeSugerido()).isEqualByComparingTo("8500.00");
	}

	@Test
	@DisplayName("Particular de un turno de practica: el arancel de la practica, no el precio de la oferta (V83)")
	void particular_de_un_turno_de_practica_cobra_el_arancel() {
		given(cobroPrevio.modo(ORG)).willReturn(ModoCobroPrevio.AVISO);
		given(ofertas.precioDe(ORG, SEDE, 42L))
				.willReturn(Optional.of(new PrecioDeOferta(42L, null, "ARS", true, false)));
		Turno turno = turno(301L);
		ReflectionTestUtils.setField(turno, "practicaId", 3L);
		given(importes.particular(ORG, SEDE, 3L, turno.getInicio()))
				.willReturn(Optional.of(new ImporteDeRecepcion(new BigDecimal("20000.00"), "ARS", true,
						new BigDecimal("20000.00"), null)));

		PrepagoView vista = prepago.de(ORG, SEDE, turno, particular(turno));

		assertThat(vista.estado()).isEqualTo(PrepagoView.PENDIENTE);
		assertThat(vista.importeSugerido()).isEqualByComparingTo("20000.00");
		assertThat(vista.importeTotal()).isEqualByComparingTo("20000.00");
		assertThat(vista.concepto()).isEqualTo(PrepagoView.PARTICULAR);
	}

	@Test
	@DisplayName("OBLIGATORIO y con cobertura: PENDIENTE con el coseguro cotizado por billing")
	void obligatorio_con_cobertura() {
		given(cobroPrevio.modo(ORG)).willReturn(ModoCobroPrevio.OBLIGATORIO);
		Turno turno = turno(301L);
		given(importes.conCobertura(ORG, SEDE, 128L, 42L, 412L, turno.getInicio()))
				.willReturn(Optional.of(new ImporteDeRecepcion(new BigDecimal("2500.00"), "ARS", false)));

		PrepagoView vista = prepago.de(ORG, SEDE, turno, conCobertura(turno));

		assertThat(vista.estado()).isEqualTo(PrepagoView.PENDIENTE);
		assertThat(vista.importeSugerido()).isEqualByComparingTo("2500.00");
		assertThat(vista.concepto()).isEqualTo(PrepagoView.COSEGURO);
		assertThat(vista.obligatorio()).isTrue();
	}

	@Test
	@DisplayName("con cobertura que cubre todo no hay nada que cobrar: NO_EXIGIDO aunque sea obligatorio")
	void cobertura_total() {
		given(cobroPrevio.modo(ORG)).willReturn(ModoCobroPrevio.OBLIGATORIO);
		Turno turno = turno(301L);
		given(importes.conCobertura(anyLong(), anyLong(), anyLong(), anyLong(), any(), any()))
				.willReturn(Optional.of(new ImporteDeRecepcion(BigDecimal.ZERO, "ARS", false,
						new BigDecimal("24000.00"), new BigDecimal("24000.00"))));

		PrepagoView vista = prepago.de(ORG, SEDE, turno, conCobertura(turno));

		assertThat(vista.estado()).isEqualTo(PrepagoView.NO_EXIGIDO);
		// Nada que cobrar, pero la cuenta viaja: la obra social paga los 24.000 enteros.
		assertThat(vista.importeSugerido()).isNull();
		assertThat(vista.importeTotal()).isEqualByComparingTo("24000.00");
		assertThat(vista.importeCobertura()).isEqualByComparingTo("24000.00");
	}

	@Test
	@DisplayName("el tope mensual manda a particular: el importe cotizado ya no es coseguro")
	void cobertura_que_termina_particular() {
		given(cobroPrevio.modo(ORG)).willReturn(ModoCobroPrevio.AVISO);
		Turno turno = turno(301L);
		given(importes.conCobertura(anyLong(), anyLong(), anyLong(), anyLong(), any(), any()))
				.willReturn(Optional.of(new ImporteDeRecepcion(new BigDecimal("8500.00"), "ARS", true)));

		assertThat(prepago.de(ORG, SEDE, turno, conCobertura(turno)).concepto())
				.isEqualTo(PrepagoView.PARTICULAR);
	}

	@Test
	@DisplayName("un anticipo vigente gana siempre: REGISTRADO, incluso con el cobro previo apagado")
	void registrado() {
		given(cobroPrevio.modo(ORG)).willReturn(ModoCobroPrevio.APAGADO);
		given(prepagos.prepagosDe(eq(ORG), any())).willReturn(Map.of(301L,
				new PrepagoDeTurno(301L, 88L, new BigDecimal("8500.00"), new BigDecimal("8500.00"), "ARS")));
		Turno turno = turno(301L);

		PrepagoView vista = prepago.de(ORG, SEDE, turno, particular(turno));

		assertThat(vista.estado()).isEqualTo(PrepagoView.REGISTRADO);
		assertThat(vista.cobroId()).isEqualTo(88L);
		assertThat(vista.obligatorio()).isFalse();
	}

	@Test
	@DisplayName("con el coseguro ya cobrado la cuenta viaja igual: el cierre muestra arancel y obra social")
	void registrado_con_cobertura_trae_la_cuenta() {
		given(cobroPrevio.modo(ORG)).willReturn(ModoCobroPrevio.AVISO);
		given(prepagos.prepagosDe(eq(ORG), any())).willReturn(Map.of(301L,
				new PrepagoDeTurno(301L, 153L, new BigDecimal("6600.00"), BigDecimal.ZERO, "ARS")));
		Turno turno = turno(301L);
		given(importes.conCobertura(ORG, SEDE, 128L, 42L, 412L, turno.getInicio()))
				.willReturn(Optional.of(new ImporteDeRecepcion(new BigDecimal("6600.00"), "ARS", false,
						new BigDecimal("22000.00"), new BigDecimal("15400.00"))));

		PrepagoView vista = prepago.de(ORG, SEDE, turno, conCobertura(turno));
		PrepagoView enElLote = prepago.de(ORG, SEDE, List.of(turno), Map.of(301L, conCobertura(turno)))
				.get(301L);

		for (PrepagoView v : List.of(vista, enElLote)) {
			assertThat(v.estado()).isEqualTo(PrepagoView.REGISTRADO);
			assertThat(v.cobroId()).isEqualTo(153L);
			assertThat(v.importeSugerido()).isNull();
			assertThat(v.importeTotal()).isEqualByComparingTo("22000.00");
			assertThat(v.importeCobertura()).isEqualByComparingTo("15400.00");
		}
	}

	@Test
	@DisplayName("lote de la agenda: una pregunta por anticipos, una por precios, y cotizacion solo del validado con cobertura")
	void lote() {
		given(cobroPrevio.modo(ORG)).willReturn(ModoCobroPrevio.AVISO);
		given(ofertas.preciosDe(ORG, SEDE, List.of(42L))).willReturn(Map.of(42L, PRECIO));
		Turno sinLlegada = turno(301L);
		Turno conLlegada = turno(302L);
		given(importes.conCobertura(anyLong(), anyLong(), anyLong(), anyLong(), any(), any()))
				.willReturn(Optional.of(new ImporteDeRecepcion(new BigDecimal("2500.00"), "ARS", false)));

		Map<Long, PrepagoView> resultado = prepago.de(ORG, SEDE, List.of(sinLlegada, conLlegada),
				Map.of(302L, conCobertura(conLlegada)));

		assertThat(resultado.get(301L).importeSugerido())
				.as("antes de la llegada se lee 'si se atiende como particular'")
				.isEqualByComparingTo("8500.00");
		assertThat(resultado.get(302L).importeSugerido()).isEqualByComparingTo("2500.00");
		verify(prepagos, times(1)).prepagosDe(eq(ORG), any());
		verify(ofertas, times(1)).preciosDe(ORG, SEDE, List.of(42L));
		verify(importes, times(1)).conCobertura(anyLong(), anyLong(), anyLong(), anyLong(), any(), any());
	}

	private static Turno turno(long id) {
		Instant inicio = Instant.now().plus(Duration.ofDays(1));
		Turno turno = new Turno(ORG, SEDE, 42L, 128L, 31L, null,
				inicio, inicio.plus(Duration.ofMinutes(45)), 9L, Instant.now(), null, null);
		ReflectionTestUtils.setField(turno, "id", id);
		return turno;
	}

	private static Recepcion particular(Turno turno) {
		Recepcion recepcion = Recepcion.llegada(turno, Instant.now(), 9L);
		recepcion.atenderComoParticular("Sin cobertura", 9L, Instant.now());
		return recepcion;
	}

	private static Recepcion conCobertura(Turno turno) {
		Recepcion recepcion = Recepcion.llegada(turno, Instant.now(), 9L);
		recepcion.validarConCobertura(33L, 412L, 9L, 9L, Instant.now());
		return recepcion;
	}
}
