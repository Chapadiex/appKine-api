package com.akine.organization.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.akine.organization.application.PasarelaDePago.CobroAutorizado;
import com.akine.organization.domain.DebitoAutomatico;
import com.akine.organization.domain.Subscription;
import com.akine.organization.domain.SubscriptionStatus;
import com.akine.organization.domain.port.DebitoAutomaticoRepositoryPort;
import com.akine.organization.domain.port.SubscriptionRepositoryPort;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;

/** La conciliacion del debito contra {@code /authorized_payments/search} (deuda de la revision del 01/12). */
class ConciliacionDeDebitoTest {

	private final DebitoAutomaticoRepositoryPort debitos = mock(DebitoAutomaticoRepositoryPort.class);
	private final SubscriptionRepositoryPort subscriptions = mock(SubscriptionRepositoryPort.class);
	private final PasarelaDePago pasarela = mock(PasarelaDePago.class);
	private final DebitoAutomaticoService servicio = mock(DebitoAutomaticoService.class);
	private final ProcesadorDeDebito procesador = mock(ProcesadorDeDebito.class);

	private final RecalculoDeMontos recalculo = new RecalculoDeMontos(debitos, subscriptions,
			mock(ContratacionService.class), mock(CotizadorDeSuscripcion.class), pasarela, servicio, procesador,
			mock(PlatformTransactionManager.class));

	private DebitoAutomatico debito;

	@BeforeEach
	void setUp() {
		debito = new DebitoAutomatico(7L, 3L, "pagador@test.local", new BigDecimal("42000.00"), new BigDecimal("40"),
				new BigDecimal("1050"), "clave", 1L);
		debito.creadoEnMercadoPago("pre-1", "https://mp/init");
		Subscription activa = mock(Subscription.class);
		given(activa.getStatus()).willReturn(SubscriptionStatus.ACTIVA);
		given(subscriptions.findByOrganizationId(7L)).willReturn(Optional.of(activa));
		given(pasarela.habilitada()).willReturn(true);
		given(servicio.altaHabilitada()).willReturn(false); // aisla la conciliacion del recalculo del monto
		given(debitos.pendientesCreadosAntesDe(any(), anyInt())).willReturn(List.of());
		given(debitos.paraRecalcular(anyInt())).willReturn(List.of(debito));
	}

	@Test
	void registra_el_cobro_cuyo_aviso_se_perdio_y_saltea_los_resueltos_o_sin_pago() {
		CobroAutorizado perdido = cobro("c-1", "pago-1");
		CobroAutorizado yaRegistrado = cobro("c-2", "pago-2");
		CobroAutorizado sinPago = cobro("c-3", null);
		given(pasarela.buscarCobrosAutorizados("pre-1")).willReturn(List.of(perdido, yaRegistrado, sinPago));
		given(procesador.cobroResuelto(7L, "c-2")).willReturn(true);

		int cambiados = recalculo.recalcular(500, Instant.now());

		assertThat(cambiados).isEqualTo(1);
		verify(procesador).procesarCobro(perdido);
		verify(procesador, never()).procesarCobro(yaRegistrado);
		verify(procesador, never()).procesarCobro(sinPago);
	}

	@Test
	void una_falla_de_mercado_pago_no_corta_la_vuelta() {
		given(pasarela.buscarCobrosAutorizados("pre-1")).willThrow(new RuntimeException("timeout"));

		assertThat(recalculo.recalcular(500, Instant.now())).isZero();
		verify(procesador, never()).procesarCobro(any());
	}

	@Test
	void un_cobro_esta_resuelto_solo_con_intento_en_estado_final() {
		var intentos = mock(com.akine.organization.domain.port.IntentoDePagoRepositoryPort.class);
		var real = new ProcesadorDeDebito(debitos, intentos, mock(ContratacionService.class),
				mock(ProcesadorDePago.class), mock(com.akine.organization.domain.port.OrganizationRepositoryPort.class),
				mock(com.akine.platform.spi.audit.AuditTrail.class),
				mock(org.springframework.context.ApplicationEventPublisher.class));
		var aprobado = mock(com.akine.organization.domain.IntentoDePago.class);
		given(aprobado.getEstado()).willReturn(com.akine.organization.domain.EstadoDeIntento.APROBADO);
		var pendiente = mock(com.akine.organization.domain.IntentoDePago.class);
		given(pendiente.getEstado()).willReturn(com.akine.organization.domain.EstadoDeIntento.PENDIENTE);
		given(intentos.findByOrganizationIdAndIdempotencyKey(7L, "debito:a")).willReturn(Optional.of(aprobado));
		given(intentos.findByOrganizationIdAndIdempotencyKey(7L, "debito:p")).willReturn(Optional.of(pendiente));
		given(intentos.findByOrganizationIdAndIdempotencyKey(7L, "debito:n")).willReturn(Optional.empty());

		assertThat(real.cobroResuelto(7L, "a")).isTrue();
		assertThat(real.cobroResuelto(7L, "p")).isFalse();
		assertThat(real.cobroResuelto(7L, "n")).isFalse();
	}

	private static CobroAutorizado cobro(String id, String pagoId) {
		return new CobroAutorizado(id, "pre-1", new BigDecimal("42000.00"), "ARS", pagoId, "approved");
	}
}
