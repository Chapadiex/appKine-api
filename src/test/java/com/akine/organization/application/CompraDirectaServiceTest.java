package com.akine.organization.application;

import com.akine.organization.application.CompraDirectaService.Pedido;
import com.akine.organization.domain.CausaDeRevision;
import com.akine.organization.domain.CompraDirecta;
import com.akine.organization.domain.IntentoDePago;
import com.akine.organization.domain.Plan;
import com.akine.organization.domain.exception.PagoNoDisponibleException;
import com.akine.organization.domain.port.CompraDirectaRepositoryPort;
import com.akine.organization.domain.port.IntentoDePagoRepositoryPort;
import com.akine.organization.spi.Adicional;
import com.akine.organization.spi.CompraDirectaPagada;
import com.akine.organization.spi.Servicio;
import com.akine.platform.spi.audit.AuditTrail;
import com.akine.platform.spi.identity.CuentaDelSistema;
import com.akine.platform.spi.terminos.TerminosVigentes;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Las ramas de la compra directa que el IT no recorre (28/11/2026, tramo B): el reintento con la
 * misma clave de una compra sin preferencia, Mercado Pago caido al crear o al leer, el campo trampa
 * y el relanzamiento de un alta trabada.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CompraDirectaServiceTest {

	private static final String CLAVE = "clave-1";

	@Mock private IntentoDePagoRepositoryPort intentos;
	@Mock private CompraDirectaRepositoryPort compras;
	@Mock private PlanCatalogService planes;
	@Mock private CotizadorDeSuscripcion cotizador;
	@Mock private PasarelaDePago pasarela;
	@Mock private ProcesadorDePago procesador;
	@Mock private TerminosVigentes terminos;
	@Mock private CuentaDelSistema cuentaDelSistema;
	@Mock private AuditTrail auditTrail;
	@Mock private ApplicationEventPublisher eventos;
	@Mock private PlatformTransactionManager transactionManager;

	private CompraDirectaService service;

	@BeforeEach
	void setUp() {
		service = new CompraDirectaService(intentos, compras, planes, cotizador, pasarela, procesador, terminos,
				cuentaDelSistema, auditTrail, eventos, transactionManager);
		given(transactionManager.getTransaction(any())).willReturn(new SimpleTransactionStatus());
		given(pasarela.habilitada()).willReturn(true);
		given(pasarela.urlPublica(any())).willAnswer(i -> "https://akine.test" + i.getArgument(0));
		given(terminos.version()).willReturn(Optional.empty());
		given(cuentaDelSistema.accountId()).willReturn(99L);
		given(intentos.findCompraByIdempotencyKey(CLAVE)).willReturn(Optional.empty());
	}

	@Test
	@DisplayName("Campo trampa: responde la pagina de resultado y no guarda ni pide nada, sin mirar la clave")
	void trampa() {
		CompraDirectaService.CompraIniciada iniciada = service.crear(pedido("https://spam.test"), null);

		assertThat(iniciada.initPoint()).isEqualTo("https://akine.test/compra/resultado?ref=" + iniciada.referencia());
		verify(intentos, never()).saveAndFlush(any());
		verify(pasarela, never()).crearPreferencia(any());
	}

	@Test
	@DisplayName("La misma clave de una compra cuya preferencia fallo: 502 con el detalle guardado")
	void repetido_rechazado() {
		IntentoDePago previo = intento();
		previo.sinPreferencia("Mercado Pago no respondio a tiempo", Instant.now());
		given(intentos.findCompraByIdempotencyKey(CLAVE)).willReturn(Optional.of(previo));

		assertThatThrownBy(() -> service.crear(pedido(null), CLAVE))
				.isInstanceOf(PagoNoDisponibleException.class)
				.hasMessageContaining("no respondio a tiempo");
	}

	@Test
	@DisplayName("La misma clave mientras la preferencia se esta pidiendo: 502 reintentable")
	void repetido_sin_preferencia_todavia() {
		given(intentos.findCompraByIdempotencyKey(CLAVE)).willReturn(Optional.of(intento()));

		assertThatThrownBy(() -> service.crear(pedido(null), CLAVE))
				.isInstanceOf(PagoNoDisponibleException.class)
				.hasMessageContaining("se esta creando");
	}

	@Test
	@DisplayName("Mercado Pago falla al crear la preferencia: el intento queda sin preferencia y responde 502")
	void preferencia_que_falla() {
		given(planes.requireOfrecido("BASE")).willReturn(new Plan("BASE", "Inicial"));
		given(cotizador.cotizar(any(), any(), any(), anyInt(), any())).willReturn(new Cotizacion(
				new BigDecimal("30.00"), new BigDecimal("30.00"), BigDecimal.ZERO, BigDecimal.ZERO,
				new BigDecimal("30.00"), List.of(), new BigDecimal("1000.00"), Instant.now(),
				new BigDecimal("30000.00")));
		given(intentos.saveAndFlush(any())).willAnswer(i -> conId(i.getArgument(0), 5L));
		IntentoDePago guardado = conId(intento(), 5L);
		given(intentos.findCompraByReferencia(any())).willReturn(Optional.of(guardado));
		given(pasarela.crearPreferencia(any())).willThrow(new IllegalStateException("conexion rechazada"));

		assertThatThrownBy(() -> service.crear(pedido(null), CLAVE))
				.isInstanceOf(PagoNoDisponibleException.class)
				.hasMessageContaining("Error inesperado");
		assertThat(guardado.getDetalleEstadoMp()).contains("Error inesperado");
	}

	@Test
	@DisplayName("Leer con Mercado Pago caido responde con lo guardado")
	void ver_con_mercado_pago_caido() {
		IntentoDePago intento = conId(intento(), 7L);
		given(intentos.findCompraByReferencia(intento.getReferencia())).willReturn(Optional.of(intento));
		given(pasarela.buscarPorReferencia(any())).willThrow(new IllegalStateException("caido"));
		given(compras.findByIntentoId(7L)).willReturn(Optional.of(compra(7L)));

		assertThat(service.ver(intento.getReferencia()).estado()).isEqualTo(EstadoPublicoDeCompra.ESPERANDO_PAGO);
	}

	@Test
	@DisplayName("Una compra trabada en PROVISIONANDO se relanza una sola vez: quien toma la marca publica el evento")
	void relanza_la_trabada() {
		IntentoDePago intento = conId(intento(), 8L);
		intento.aprobadoSinCobro("123", "approved", "accredited", Instant.now());
		CompraDirecta compra = compra(8L);
		compra.provisionando();
		given(intentos.findCompraByReferencia(intento.getReferencia())).willReturn(Optional.of(intento));
		given(compras.findByIntentoId(8L)).willReturn(Optional.of(compra));
		given(compras.marcarRelanzamiento(anyLong(), any(), any())).willReturn(1, 0);

		assertThat(service.ver(intento.getReferencia()).estado()).isEqualTo(EstadoPublicoDeCompra.PROVISIONANDO);
		service.ver(intento.getReferencia());

		verify(eventos).publishEvent(new CompraDirectaPagada(intento.getReferencia()));
	}

	@Test
	@DisplayName("Devuelta antes del alta se ve DEVUELTA; cerrada por la plataforma, A_REVISAR y sin reintento")
	void estado_publico_de_una_cerrada() {
		IntentoDePago intento = intento();
		CompraDirecta devuelta = compra(1L);
		devuelta.devueltaAntesDelAlta("devuelto");
		CompraDirecta cerrada = compra(2L);
		cerrada.aRevisar(CausaDeRevision.MONTO_DISTINTO, "otro monto");
		assertThat(cerrada.admiteReintento()).isFalse();
		cerrada.cerrada("devuelto a mano");

		assertThat(CompraDirectaService.estadoPublico(intento, devuelta)).isEqualTo(EstadoPublicoDeCompra.DEVUELTA);
		assertThat(CompraDirectaService.estadoPublico(intento, cerrada)).isEqualTo(EstadoPublicoDeCompra.A_REVISAR);
		assertThat(cerrada.getCausaRevision()).isEqualTo(CausaDeRevision.MONTO_DISTINTO);
	}

	// --- apoyo ----------------------------------------------------------------------------------

	private static Pedido pedido(String trampa) {
		return new Pedido("BASE", Set.of(Servicio.KINESIOLOGIA), Set.of(Adicional.IA), 1, "Sintetica", "DePrueba",
				"dueno@ejemplo.test", null, "Centro Sintetico", null, null, true, null, trampa);
	}

	private static IntentoDePago intento() {
		String hash = CompraDirectaService.hashDe(pedido(null), OrganizationService.TIMEZONE_POR_DEFECTO);
		return IntentoDePago.paraCompra("BASE", Set.of(Servicio.KINESIOLOGIA), EnumSet.of(Adicional.IA), 1,
				new BigDecimal("30.00"), BigDecimal.ZERO, new BigDecimal("30.00"), new BigDecimal("1000.00"),
				new BigDecimal("30000.00"), CLAVE, hash, 99L, Instant.now());
	}

	private static CompraDirecta compra(long intentoId) {
		CompraDirecta compra = new CompraDirecta(intentoId, "Sintetica", "DePrueba", "dueno@ejemplo.test", null,
				"Centro Sintetico", null, OrganizationService.TIMEZONE_POR_DEFECTO, null);
		ReflectionTestUtils.setField(compra, "id", intentoId + 100);
		return compra;
	}

	private static IntentoDePago conId(IntentoDePago intento, long id) {
		ReflectionTestUtils.setField(intento, "id", id);
		return intento;
	}
}
