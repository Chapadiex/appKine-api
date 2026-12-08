package com.akine.organization.spi;

/**
 * Condicion del centro frente al IVA. Define que comprobante emite a un consumidor final: C para
 * monotributo y exento, B para responsable inscripto (codigos de ARCA 11 y 6).
 */
public enum CondicionIva {
	MONOTRIBUTO(11, 13, "C"),
	RESPONSABLE_INSCRIPTO(6, 8, "B"),
	EXENTO(11, 13, "C");

	private final int tipoComprobanteConsumidorFinal;
	private final int tipoNotaDeCredito;
	private final String letra;

	CondicionIva(int tipoComprobanteConsumidorFinal, int tipoNotaDeCredito, String letra) {
		this.tipoComprobanteConsumidorFinal = tipoComprobanteConsumidorFinal;
		this.tipoNotaDeCredito = tipoNotaDeCredito;
		this.letra = letra;
	}

	/** Codigo de ARCA (CbteTipo) del comprobante de esa clase: 11/13 para C, 6/8 para B. */
	public int tipoComprobante(ClaseDeComprobante clase) {
		return clase == ClaseDeComprobante.FACTURA ? tipoComprobanteConsumidorFinal : tipoNotaDeCredito;
	}

	/** Codigo de ARCA (CbteTipo) de la factura a consumidor final. */
	public int tipoComprobanteConsumidorFinal() {
		return tipoComprobanteConsumidorFinal;
	}

	public String letra() {
		return letra;
	}
}
