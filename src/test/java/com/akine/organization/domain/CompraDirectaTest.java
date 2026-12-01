package com.akine.organization.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Los estados de una compra directa desde la landing (28/11/2026, tramo B): un aviso que llega tarde
 * no pisa una compra ya resuelta, y del correo del comprador se muestra solo lo necesario.
 */
class CompraDirectaTest {

	@Test
	@DisplayName("Una compra nace esperando el pago, con los datos del comprador")
	void nace_esperando_el_pago() {
		CompraDirecta compra = compra("dueno@ejemplo.test");

		assertThat(compra.getEstado()).isEqualTo(EstadoDeCompra.ESPERANDO_PAGO);
		assertThat(compra.getId()).isNull();
		assertThat(compra.getIntentoId()).isEqualTo(7L);
		assertThat(compra.getNombre()).isEqualTo("Sintetica");
		assertThat(compra.getApellido()).isEqualTo("DePrueba");
		assertThat(compra.getEmail()).isEqualTo("dueno@ejemplo.test");
		assertThat(compra.getTelefono()).isEqualTo("3510000000");
		assertThat(compra.getNombreCentro()).isEqualTo("Centro Sintetico");
		assertThat(compra.getCiudad()).isEqualTo("Cordoba");
		assertThat(compra.getZonaHoraria()).isEqualTo("America/Argentina/Cordoba");
		assertThat(compra.getTerminosVersion()).isEqualTo("2026-11-19");
		assertThat(compra.getOrganizationId()).isNull();
		assertThat(compra.getVersion()).isZero();
		assertThat(compra.admiteReintento()).isFalse();
	}

	@Test
	@DisplayName("Solo una compra que espera el pago pasa a provisionando; una lista no retrocede")
	void provisionando_solo_desde_esperando_pago() {
		CompraDirecta compra = compra("dueno@ejemplo.test");

		compra.provisionando();

		assertThat(compra.getEstado()).isEqualTo(EstadoDeCompra.PROVISIONANDO);
		assertThat(compra.admiteReintento()).isTrue();

		compra.lista(42L);
		compra.provisionando();

		assertThat(compra.getEstado()).isEqualTo(EstadoDeCompra.LISTA);
		assertThat(compra.getOrganizationId()).isEqualTo(42L);
		assertThat(compra.admiteReintento()).isFalse();
	}

	@Test
	@DisplayName("A revisar guarda la causa y el motivo recortado; solo el alta fallida admite reintento")
	void a_revisar() {
		CompraDirecta fallida = compra("dueno@ejemplo.test");
		fallida.aRevisar(CausaDeRevision.ALTA_FALLIDA, "m".repeat(300));

		assertThat(fallida.getEstado()).isEqualTo(EstadoDeCompra.A_REVISAR);
		assertThat(fallida.getCausaRevision()).isEqualTo(CausaDeRevision.ALTA_FALLIDA);
		assertThat(fallida.getMotivo()).hasSize(200);
		assertThat(fallida.admiteReintento()).isTrue();

		CompraDirecta otroMonto = compra("dueno@ejemplo.test");
		otroMonto.aRevisar(CausaDeRevision.MONTO_DISTINTO, "llego otro monto");

		assertThat(otroMonto.admiteReintento()).isFalse();
	}

	@Test
	@DisplayName("Una compra lista o cerrada no vuelve a revision por un aviso tardio")
	void a_revisar_no_pisa_una_compra_resuelta() {
		CompraDirecta lista = compra("dueno@ejemplo.test");
		lista.lista(42L);
		lista.aRevisar(CausaDeRevision.ALTA_FALLIDA, "aviso tardio");

		assertThat(lista.getEstado()).isEqualTo(EstadoDeCompra.LISTA);
		assertThat(lista.getCausaRevision()).isNull();
		assertThat(lista.getMotivo()).isNull();

		CompraDirecta cerrada = compra("dueno@ejemplo.test");
		cerrada.cerrada("devuelto a mano");
		cerrada.aRevisar(CausaDeRevision.ALTA_FALLIDA, "aviso tardio");

		assertThat(cerrada.getEstado()).isEqualTo(EstadoDeCompra.CERRADA);
		assertThat(cerrada.getMotivo()).isEqualTo("devuelto a mano");
	}

	@Test
	@DisplayName("Un segundo pago manda a revision, salvo que el centro ya exista; en una cerrada solo deja la causa")
	void segundo_pago() {
		CompraDirecta esperando = compra("dueno@ejemplo.test");
		esperando.segundoPago("llego otro pago aprobado");

		assertThat(esperando.getEstado()).isEqualTo(EstadoDeCompra.A_REVISAR);
		assertThat(esperando.getCausaRevision()).isEqualTo(CausaDeRevision.SEGUNDO_PAGO);
		assertThat(esperando.getMotivo()).isEqualTo("llego otro pago aprobado");

		CompraDirecta lista = compra("dueno@ejemplo.test");
		lista.lista(42L);
		lista.segundoPago("llego otro pago aprobado");

		assertThat(lista.getEstado()).isEqualTo(EstadoDeCompra.LISTA);
		assertThat(lista.getCausaRevision()).isNull();

		CompraDirecta cerrada = compra("dueno@ejemplo.test");
		cerrada.cerrada("devuelto a mano");
		cerrada.segundoPago("llego otro pago aprobado");

		assertThat(cerrada.getEstado()).isEqualTo(EstadoDeCompra.CERRADA);
		assertThat(cerrada.getCausaRevision()).isEqualTo(CausaDeRevision.SEGUNDO_PAGO);
		assertThat(cerrada.getMotivo()).isEqualTo("devuelto a mano");
	}

	@Test
	@DisplayName("Una devolucion antes del alta cierra la compra; con el centro ya creado no la toca")
	void devuelta_antes_del_alta() {
		CompraDirecta esperando = compra("dueno@ejemplo.test");
		esperando.devueltaAntesDelAlta("Mercado Pago informo la devolucion");

		assertThat(esperando.getEstado()).isEqualTo(EstadoDeCompra.CERRADA);
		assertThat(esperando.getCausaRevision()).isEqualTo(CausaDeRevision.DEVUELTO);
		assertThat(esperando.getMotivo()).isEqualTo("Mercado Pago informo la devolucion");

		CompraDirecta lista = compra("dueno@ejemplo.test");
		lista.lista(42L);
		lista.devueltaAntesDelAlta("Mercado Pago informo la devolucion");

		assertThat(lista.getEstado()).isEqualTo(EstadoDeCompra.LISTA);
		assertThat(lista.getCausaRevision()).isNull();
	}

	@Test
	@DisplayName("Del correo del comprador se muestra la primera letra y el dominio")
	void correo_enmascarado() {
		assertThat(compra("dueno@ejemplo.test").emailEnmascarado()).isEqualTo("d•••@ejemplo.test");
		assertThat(compra("sin-arroba").emailEnmascarado()).isEqualTo("•••");
		assertThat(compra("@ejemplo.test").emailEnmascarado()).isEqualTo("•••");
	}

	private static CompraDirecta compra(String email) {
		return new CompraDirecta(7L, "Sintetica", "DePrueba", email, "3510000000", "Centro Sintetico", "Cordoba",
				"America/Argentina/Cordoba", "2026-11-19");
	}
}
