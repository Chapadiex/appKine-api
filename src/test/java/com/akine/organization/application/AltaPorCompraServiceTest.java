package com.akine.organization.application;

import com.akine.organization.domain.CausaDeRevision;
import com.akine.organization.domain.CompraDirecta;
import com.akine.organization.domain.EstadoDeCompra;
import com.akine.organization.domain.EstadoDeIntento;
import com.akine.organization.domain.IntentoDePago;
import com.akine.organization.domain.exception.IntentoDePagoNotFoundException;
import com.akine.organization.domain.exception.OrganizationNotFoundException;
import com.akine.organization.domain.port.CompraDirectaRepositoryPort;
import com.akine.organization.domain.port.IntentoDePagoRepositoryPort;
import com.akine.organization.domain.port.SubscriptionRepositoryPort;
import com.akine.organization.spi.Adicional;
import com.akine.organization.spi.AltaPorCompra.Decision;
import com.akine.organization.spi.CompraNoReintentableException;
import com.akine.organization.spi.Servicio;
import com.akine.platform.spi.audit.AuditTrail;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Que el reintento de la plataforma solo cree un centro cuando el alta fallo (28/11/2026, tramo B
 * §9.11): nunca con otro monto, un segundo pago o una devolucion.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AltaPorCompraServiceTest {

	private static final UUID REFERENCIA = UUID.fromString("0e6c3f4a-1b2d-4c5e-8f90-a1b2c3d4e5f6");

	@Mock private IntentoDePagoRepositoryPort intentos;
	@Mock private CompraDirectaRepositoryPort compras;
	@Mock private SubscriptionRepositoryPort subscriptions;
	@Mock private CobroDeSuscripcionService cobros;
	@Mock private AuditTrail auditTrail;
	@Mock private ApplicationEventPublisher eventos;

	private AltaPorCompraService service;
	private IntentoDePago intento;
	private CompraDirecta compra;

	@BeforeEach
	void setUp() {
		service = new AltaPorCompraService(intentos, compras, subscriptions, cobros, auditTrail, eventos);
		intento = IntentoDePago.paraCompra("BASE", Set.of(Servicio.KINESIOLOGIA), EnumSet.noneOf(Adicional.class), 1,
				new BigDecimal("30.00"), BigDecimal.ZERO, new BigDecimal("30.00"), new BigDecimal("1000.00"),
				new BigDecimal("30000.00"), "clave", "hash", 99L, Instant.now());
		ReflectionTestUtils.setField(intento, "id", 3L);
		intento.aprobadoSinCobro("123", "approved", "accredited", Instant.now());
		compra = new CompraDirecta(3L, "Sintetica", "DePrueba", "dueno@ejemplo.test", null, "Centro Sintetico", null,
				"America/Argentina/Cordoba", null);
		given(intentos.findCompraByReferencia(REFERENCIA)).willReturn(Optional.of(intento));
		given(intentos.findByReferenciaForUpdate(REFERENCIA)).willReturn(Optional.of(intento));
		given(compras.findByIntentoId(3L)).willReturn(Optional.of(compra));
	}

	@Test
	@DisplayName("No existe: 404; existe pero es el pago de un centro: 409")
	void no_es_compra() {
		given(intentos.findCompraByReferencia(REFERENCIA)).willReturn(Optional.empty());
		given(intentos.existsByReferencia(REFERENCIA)).willReturn(false, true);

		assertThatThrownBy(() -> service.exigirReintentable(REFERENCIA))
				.isInstanceOf(IntentoDePagoNotFoundException.class);
		assertThatThrownBy(() -> service.exigirReintentable(REFERENCIA))
				.isInstanceOf(CompraNoReintentableException.class)
				.hasMessageContaining("No es una compra directa");
	}

	@Test
	@DisplayName("Esperando pago o cerrada: 409")
	void esperando_o_cerrada() {
		assertThatThrownBy(() -> service.exigirReintentable(REFERENCIA))
				.isInstanceOf(CompraNoReintentableException.class)
				.hasMessageContaining("todavia no tiene un pago aprobado");
		compra.cerrada("devuelto");
		assertThatThrownBy(() -> service.exigirReintentable(REFERENCIA))
				.isInstanceOf(CompraNoReintentableException.class)
				.hasMessageContaining("se cerro sin cobro");
	}

	@Test
	@DisplayName("A revisar por otro monto o un segundo pago: 409 con el texto para la plataforma, y preparar no la crea")
	void otra_causa_no_se_reintenta() {
		compra.aRevisar(CausaDeRevision.MONTO_DISTINTO, "Mercado Pago informo 1 ARS");
		assertThatThrownBy(() -> service.exigirReintentable(REFERENCIA))
				.isInstanceOf(CompraNoReintentableException.class)
				.hasMessageContaining(AltaPorCompraService.NO_REINTENTABLE)
				.hasMessageContaining("MONTO_DISTINTO");
		assertThat(service.preparar(REFERENCIA).decision()).isEqualTo(Decision.NO_APTA);
	}

	@Test
	@DisplayName("Trabada en PROVISIONANDO o a revisar porque el alta fallo: se reintenta; LISTA es no-op")
	void alta_fallida_se_reintenta() {
		compra.provisionando();
		assertThatCode(() -> service.exigirReintentable(REFERENCIA)).doesNotThrowAnyException();
		assertThat(service.preparar(REFERENCIA).decision()).isEqualTo(Decision.APTA);

		compra.aRevisar(CausaDeRevision.ALTA_FALLIDA, "fallo");
		assertThatCode(() -> service.exigirReintentable(REFERENCIA)).doesNotThrowAnyException();
		assertThat(service.preparar(REFERENCIA).decision()).isEqualTo(Decision.APTA);

		compra.lista(9L);
		assertThatCode(() -> service.exigirReintentable(REFERENCIA)).doesNotThrowAnyException();
		assertThat(service.preparar(REFERENCIA).decision()).isEqualTo(Decision.LISTA);
	}

	@Test
	@DisplayName("Un alta que falla sobre una compra a revisar por otro monto no le cambia la causa ni avisa otra vez")
	void marcar_no_pisa_otra_causa() {
		compra.aRevisar(CausaDeRevision.MONTO_DISTINTO, "otro monto");

		service.marcarARevisar(REFERENCIA, "No se pudo crear el centro");

		assertThat(compra.getCausaRevision()).isEqualTo(CausaDeRevision.MONTO_DISTINTO);
		assertThat(compra.getMotivo()).isEqualTo("otro monto");
		verify(compras, never()).saveAndFlush(any());
		verifyNoInteractions(eventos);
	}

	@Test
	@DisplayName("El alta que falla deja la compra A_REVISAR por ALTA_FALLIDA y avisa una vez")
	void marcar_alta_fallida() {
		compra.provisionando();

		service.marcarARevisar(REFERENCIA, "No se pudo crear el centro: plan no ofrecido");

		assertThat(compra.getEstado()).isEqualTo(EstadoDeCompra.A_REVISAR);
		assertThat(compra.getCausaRevision()).isEqualTo(CausaDeRevision.ALTA_FALLIDA);
		verify(eventos).publishEvent(any(com.akine.organization.spi.PagoARevisar.class));
	}

	@Test
	@DisplayName("Un reintento que vuelve a fallar actualiza el motivo y no repite el aviso a la plataforma")
	void reintento_que_vuelve_a_fallar() {
		compra.aRevisar(CausaDeRevision.ALTA_FALLIDA, "primer intento");

		service.marcarARevisar(REFERENCIA, "segundo intento");

		assertThat(compra.getMotivo()).isEqualTo("segundo intento");
		assertThat(intento.getEstado()).isEqualTo(EstadoDeIntento.A_REVISAR);
		verify(compras).saveAndFlush(compra);
		verifyNoInteractions(eventos);
	}

	@Test
	@DisplayName("Una compra ya lista no se marca a revisar por un aviso tardio")
	void marcar_no_pisa_una_lista() {
		compra.lista(9L);

		service.marcarARevisar(REFERENCIA, "aviso tardio");

		assertThat(compra.getEstado()).isEqualTo(EstadoDeCompra.LISTA);
		verify(compras, never()).saveAndFlush(any());
		verifyNoInteractions(eventos);
	}

	@Test
	@DisplayName("Si el pago dejo de estar aprobado mientras el alta estaba trabada, no se crea el centro")
	void pago_que_dejo_de_estar_aprobado() {
		compra.provisionando();
		intento.devuelto("refunded", "refunded", Instant.now());

		assertThat(service.preparar(REFERENCIA).decision()).isEqualTo(Decision.NO_APTA);
		assertThat(service.preparar(REFERENCIA).motivo()).contains("ya no esta aprobado").contains("refunded");
	}

	@Test
	@DisplayName("Una referencia que no existe, que es el pago de un centro o que quedo sin compra no se marca a revisar")
	void marcar_una_referencia_que_no_sirve() {
		assertThatThrownBy(() -> service.marcarARevisar(UUID.randomUUID(), "fallo"))
				.isInstanceOf(IntentoDePagoNotFoundException.class);

		IntentoDePago delCentro = new IntentoDePago(10L, 20L, "BASE", Set.of(Servicio.KINESIOLOGIA),
				EnumSet.noneOf(Adicional.class), 1, new BigDecimal("30.00"), BigDecimal.ZERO, new BigDecimal("30.00"),
				new BigDecimal("1000.00"), new BigDecimal("30000.00"), "clave-centro", 5L, Instant.now());
		given(intentos.findByReferenciaForUpdate(delCentro.getReferencia())).willReturn(Optional.of(delCentro));
		assertThatThrownBy(() -> service.marcarARevisar(delCentro.getReferencia(), "fallo"))
				.isInstanceOf(CompraNoReintentableException.class);

		given(compras.findByIntentoId(3L)).willReturn(Optional.empty());
		assertThatThrownBy(() -> service.marcarARevisar(REFERENCIA, "fallo"))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining("sin compra");

		verify(compras, never()).saveAndFlush(any());
		verifyNoInteractions(eventos);
	}

	@Test
	@DisplayName("Acreditar en un centro sin suscripcion falla antes de registrar el cobro")
	void acreditar_sin_suscripcion() {
		assertThatThrownBy(() -> service.acreditar(REFERENCIA, 77L))
				.isInstanceOf(OrganizationNotFoundException.class);
		verifyNoInteractions(cobros);
	}
}
