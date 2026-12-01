package com.akine.identity.application;

import com.akine.organization.spi.AltaDeCentro;
import com.akine.organization.spi.AltaPorCompra;
import com.akine.organization.spi.AltaPorCompra.Decision;
import com.akine.organization.spi.AltaPorCompra.Preparacion;
import com.akine.platform.spi.identity.CuentaDelSistema;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * La transaccion del alta de un centro comprado (28/11/2026, tramo B §3.3 y §9.10): todo o nada.
 *
 * <ol>
 *   <li>toma el intento {@code FOR UPDATE} ({@link AltaPorCompra#preparar}) y, si la compra ya esta
 *       LISTA o el pago ya no esta aprobado, no crea nada;</li>
 *   <li>da de alta el centro activo, sin prueba, con la primera sede del nombre del centro, e invita
 *       al comprador como duenio ({@link AltaDeCentroPlataformaService}), firmado por la cuenta del
 *       sistema;</li>
 *   <li>acredita el pago en el centro nuevo ({@link AltaPorCompra#acreditar}).</li>
 * </ol>
 *
 * <p>Bean aparte de {@link AltaPorCompraDirecta} para que la llamada pase por el proxy. Una
 * excepcion la deshace entera y se propaga: quien llama la atrapa <b>fuera</b> de esta transaccion
 * y escribe A_REVISAR en otra (trampa de {@code UnexpectedRollbackException}).
 */
@Service
public class UnidadDeAltaPorCompra {

	private final AltaPorCompra altaPorCompra;
	private final AltaDeCentroPlataformaService altaDeCentro;
	private final CuentaDelSistema cuentaDelSistema;

	public UnidadDeAltaPorCompra(AltaPorCompra altaPorCompra, AltaDeCentroPlataformaService altaDeCentro,
			CuentaDelSistema cuentaDelSistema) {
		this.altaPorCompra = altaPorCompra;
		this.altaDeCentro = altaDeCentro;
		this.cuentaDelSistema = cuentaDelSistema;
	}

	/** @return lo que decidio {@link AltaPorCompra#preparar}; con APTA, el centro ya quedo creado y acreditado */
	@Transactional(propagation = Propagation.REQUIRES_NEW, isolation = Isolation.READ_COMMITTED)
	public Preparacion crearYAcreditar(UUID referencia) {
		Preparacion preparacion = altaPorCompra.preparar(referencia);
		if (preparacion.decision() != Decision.APTA) {
			return preparacion;
		}
		AltaDeCentroPlataformaService.Resultado centro = altaDeCentro.darDeAlta(new AltaDeCentro.Comando(
				preparacion.nombreCentro(), preparacion.nombreCentro(), preparacion.zonaHoraria(),
				preparacion.planCode(), preparacion.servicios(), preparacion.adicionales(), false, null,
				cuentaDelSistema.accountId()), preparacion.emailDuenio());
		altaPorCompra.acreditar(referencia, centro.organizationId());
		return preparacion;
	}
}
