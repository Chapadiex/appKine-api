package com.akine.identity.application;

import com.akine.organization.spi.AltaPorCompra;
import com.akine.organization.spi.AltaPorCompra.Decision;
import com.akine.organization.spi.AltaPorCompra.Preparacion;
import com.akine.organization.spi.CompraDirectaPagada;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** Lo que hace el alta por compra directa cuando no termina (tramo B §9.10). */
class AltaPorCompraDirectaTest {

	private static final UUID REFERENCIA = UUID.fromString("7d2e9a10-4b3c-4f1e-9a8b-0c1d2e3f4a5b");

	private UnidadDeAltaPorCompra unidad;
	private AltaPorCompra altaPorCompra;
	private AltaPorCompraDirecta alta;

	@BeforeEach
	void setUp() {
		unidad = mock(UnidadDeAltaPorCompra.class);
		altaPorCompra = mock(AltaPorCompra.class);
		alta = new AltaPorCompraDirecta(unidad, altaPorCompra, Runnable::run);
	}

	@Test
	@DisplayName("Si el alta falla, la compra queda a revisar con el motivo, en otra transaccion")
	void falla_y_marca() {
		given(unidad.crearYAcreditar(REFERENCIA)).willThrow(new IllegalStateException("plan no ofrecido"));

		assertThat(alta.ejecutar(REFERENCIA)).isEqualTo(Decision.NO_APTA);

		verify(altaPorCompra).marcarARevisar(REFERENCIA, "No se pudo crear el centro: plan no ofrecido");
	}

	@Test
	@DisplayName("Una falla sin mensaje usa el nombre de la excepcion; NO_APTA tambien marca; LISTA no")
	void sin_mensaje_no_apta_y_lista() {
		given(unidad.crearYAcreditar(REFERENCIA)).willThrow(new IllegalStateException());
		alta.ejecutar(REFERENCIA);
		verify(altaPorCompra).marcarARevisar(REFERENCIA, "No se pudo crear el centro: IllegalStateException");

		AltaPorCompra otra = mock(AltaPorCompra.class);
		UnidadDeAltaPorCompra noApta = mock(UnidadDeAltaPorCompra.class);
		given(noApta.crearYAcreditar(REFERENCIA)).willReturn(Preparacion.noApta("devuelto"));
		new AltaPorCompraDirecta(noApta, otra, Runnable::run).reintentar(REFERENCIA);
		verify(otra).marcarARevisar(REFERENCIA, "devuelto");

		AltaPorCompra sinMarca = mock(AltaPorCompra.class);
		UnidadDeAltaPorCompra lista = mock(UnidadDeAltaPorCompra.class);
		given(lista.crearYAcreditar(REFERENCIA)).willReturn(Preparacion.lista(9L));
		new AltaPorCompraDirecta(lista, sinMarca, Runnable::run).reintentar(REFERENCIA);
		verify(sinMarca, never()).marcarARevisar(eq(REFERENCIA), anyString());
	}

	@Test
	@DisplayName("Si ni siquiera se puede marcar a revisar, el hilo del ejecutor no revienta: queda para relanzar")
	void ni_siquiera_marca() {
		given(unidad.crearYAcreditar(REFERENCIA)).willThrow(new IllegalStateException("base caida"));
		willThrow(new IllegalStateException("base caida")).given(altaPorCompra)
				.marcarARevisar(eq(REFERENCIA), anyString());

		assertThatCode(() -> alta.alPagarse(new CompraDirectaPagada(REFERENCIA))).doesNotThrowAnyException();
	}
}
