package com.akine.billing.domain.port;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import com.akine.billing.domain.ComprobanteFiscal;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** Acceso a {@code comprobante_fiscal}, propiedad de {@code billing}. */
public interface ComprobanteFiscalRepositoryPort {

	/**
	 * Crea la factura PENDIENTE del cobro si no tiene una viva ({@code ON CONFLICT DO NOTHING}): el
	 * doble click y la emision automatica que corre a la vez terminan en la misma fila.
	 */
	void asegurarFactura(long organizationId, long consultorioId, long cobroId, BigDecimal importe, String moneda,
			Long cuentaId);

	/** Igual, la nota de credito de una factura. */
	void asegurarNotaDeCredito(long organizationId, long consultorioId, long cobroId, long facturaId,
			BigDecimal importe, String moneda, Long cuentaId);

	/** La factura no cancelada del cobro, tomada {@code FOR UPDATE}. */
	Optional<ComprobanteFiscal> facturaVivaParaActualizar(long organizationId, long cobroId);

	/** La nota de credito de una factura, tomada {@code FOR UPDATE}. */
	Optional<ComprobanteFiscal> notaDeCreditoParaActualizar(long organizationId, long facturaId);

	List<ComprobanteFiscal> delCobro(long organizationId, long consultorioId, long cobroId);

	Optional<ComprobanteFiscal> enLaSede(long organizationId, long consultorioId, long comprobanteId);

	Page<ComprobanteFiscal> deLaSede(long organizationId, long consultorioId, Pageable pagina);

	ComprobanteFiscal saveAndFlush(ComprobanteFiscal comprobante);
}
