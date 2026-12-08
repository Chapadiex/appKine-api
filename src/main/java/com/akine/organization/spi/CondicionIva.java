package com.akine.organization.spi;

/**
 * Condicion del centro frente al IVA. Define que comprobante emite a un consumidor final: C para
 * monotributo y exento, B para responsable inscripto (codigos de ARCA 11 y 6).
 */
public enum CondicionIva {
	MONOTRIBUTO(11, "C"),
	RESPONSABLE_INSCRIPTO(6, "B"),
	EXENTO(11, "C");

	private final int tipoComprobanteConsumidorFinal;
	private final String letra;

	CondicionIva(int tipoComprobanteConsumidorFinal, String letra) {
		this.tipoComprobanteConsumidorFinal = tipoComprobanteConsumidorFinal;
		this.letra = letra;
	}

	/** Codigo de ARCA (CbteTipo) de la factura a consumidor final. */
	public int tipoComprobanteConsumidorFinal() {
		return tipoComprobanteConsumidorFinal;
	}

	public String letra() {
		return letra;
	}
}
