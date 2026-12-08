package com.akine.organization.domain.port;

/** El registro de comprobantes de la ARCA simulada ({@code arca_simulada_numero}), por CUIT. */
public interface ArcaSimuladaNumeroPort {

	/** 0 si ese CUIT nunca emitio ese tipo en ese punto de venta. */
	long ultimo(String cuit, int puntoVenta, int tipoComprobante);

	/** Anota un comprobante autorizado; nunca hace retroceder la cuenta. */
	void registrar(String cuit, int puntoVenta, int tipoComprobante, long numero);
}
