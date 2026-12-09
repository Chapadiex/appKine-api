package com.akine.organization.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * La clave de Anthropic con la que se atiende la IA de un centro (tabla {@code ia_credencial_del_centro}).
 *
 * @param clave       la clave en claro, o {@code null} si no se pudo descifrar (cambio la clave del despliegue).
 *                    Nunca sale por la API ni va a un log: {@link #toString()} no la incluye
 * @param ultimos4    los ultimos cuatro caracteres, lo unico que se muestra
 * @param cargadaPor  la cuenta que la cargo; {@code null} si se desconoce
 * @param workspaceId workspace de Anthropic de la credencial de plataforma; {@code null} en la del centro
 * @param modelo      el modelo de la credencial de plataforma; {@code null} usa el del despliegue
 * @param version     cambia con cada escritura (sale de una secuencia: no se repite aunque se borre y se vuelva a cargar)
 */
public record IaCredencial(
		long organizationId,
		Origen origen,
		String proveedor,
		String clave,
		String ultimos4,
		Long cargadaPor,
		Instant cargadaEn,
		String workspaceId,
		String modelo,
		long version) {

	/** Quien la cargo, que decide a que modalidad sirve. */
	public enum Origen {
		/** La carga el administrador de plataforma: IA integrada. */
		PLATAFORMA,
		/** La carga el ORG_ADMIN del centro: IA propia. */
		CENTRO
	}

	public static final String ANTHROPIC = "ANTHROPIC";

	public IaCredencial {
		Objects.requireNonNull(origen, "origen");
		Objects.requireNonNull(proveedor, "proveedor");
	}

	/** Los ultimos cuatro caracteres de una clave: lo unico que se muestra o se audita. */
	public static String ultimos4(String clave) {
		return clave.substring(Math.max(0, clave.length() - 4));
	}

	public boolean utilizable() {
		return clave != null;
	}

	@Override
	public String toString() {
		return "IaCredencial[organizationId=" + organizationId + ", origen=" + origen + ", proveedor=" + proveedor
				+ ", clave=***" + ultimos4 + ", version=" + version + "]";
	}
}
