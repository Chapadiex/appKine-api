package com.akine.organization.spi;

import java.util.Objects;

/**
 * Con que se atiende la IA de un centro: el nivel y, si hay, la clave de Anthropic que corresponde, ya
 * descifrada, con el modelo y el effort a usar. Sin respaldo: si {@link #utilizable()} es falso o la clave falla,
 * la funcion falla; no hay otro modelo al que caer.
 *
 * @param clave   la clave en claro, o {@code null} si no hay una utilizable. Nunca va a un log ni a una
 *                respuesta: {@link #toString()} no la incluye
 * @param modelo  el de la credencial o el del despliegue; {@code null} sin credencial
 * @param effort  {@code output_config.effort}; {@code null} sin credencial
 * @param version cambia con cada alta, reemplazo o baja de la credencial: sirve para no reusar un cliente viejo
 */
public record CredencialDeIa(
		NivelIa nivelIa,
		Estado estado,
		String proveedor,
		String clave,
		String modelo,
		String effort,
		long version) {

	/** Por que la IA del centro responde o no. */
	public enum Estado {
		/** Hay una credencial que corresponde a el nivel y se pudo descifrar. */
		DISPONIBLE,
		/** El centro no contrato IA. */
		SIN_IA,
		/** Tiene IA pero no hay credencial del origen que le corresponde (la de plataforma, o la del centro). */
		SIN_CREDENCIAL,
		/** Hay credencial pero no se puede descifrar (cambio la clave del despliegue): hay que volver a cargarla. */
		CREDENCIAL_INUTILIZABLE
	}

	public CredencialDeIa {
		Objects.requireNonNull(nivelIa, "nivelIa");
		Objects.requireNonNull(estado, "estado");
	}

	public static CredencialDeIa sinIa() {
		return new CredencialDeIa(NivelIa.NINGUNA, Estado.SIN_IA, null, null, null, null, -1);
	}

	public boolean utilizable() {
		return estado == Estado.DISPONIBLE;
	}

	@Override
	public String toString() {
		return "CredencialDeIa[nivelIa=" + nivelIa + ", estado=" + estado + ", proveedor=" + proveedor
				+ ", clave=" + (clave == null ? "(sin clave)" : "***") + ", modelo=" + modelo + ", effort=" + effort
				+ ", version=" + version + "]";
	}
}
