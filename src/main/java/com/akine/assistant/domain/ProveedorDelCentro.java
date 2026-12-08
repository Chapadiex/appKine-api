package com.akine.assistant.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * El modelo que eligio un centro para su asistente y, si la cargo, su clave de Anthropic.
 *
 * @param claveAnthropic la clave en claro, o {@code null} si no hay (o no se pudo descifrar). Nunca sale
 *                       por la API ni va al log: {@link #toString()} no la incluye
 * @param ultimos4       los ultimos cuatro caracteres de la clave, lo unico que se muestra
 * @param version        sube con cada cambio de eleccion o de clave
 */
public record ProveedorDelCentro(
		long organizationId,
		EleccionDeProveedor eleccion,
		String claveAnthropic,
		String ultimos4,
		Long cargadaPor,
		Instant cargadaEn,
		long version) {

	public ProveedorDelCentro {
		Objects.requireNonNull(eleccion, "eleccion");
	}

	/** Un centro que nunca eligio: el modelo del servidor, sin clave. */
	public static ProveedorDelCentro sinElegir(long organizationId) {
		return new ProveedorDelCentro(organizationId, EleccionDeProveedor.SERVIDOR, null, null, null, null, -1);
	}

	/** Hay una clave guardada, aunque no se haya podido descifrar. */
	public boolean tieneClave() {
		return ultimos4 != null;
	}

	/** Claude elegido y una clave que se pudo descifrar: el agente puede usarlo. */
	public boolean usaClaude() {
		return eleccion == EleccionDeProveedor.CLAUDE && claveAnthropic != null;
	}

	@Override
	public String toString() {
		return "ProveedorDelCentro[organizationId=" + organizationId + ", eleccion=" + eleccion + ", clave="
				+ (ultimos4 == null ? "(sin clave)" : "***" + ultimos4) + ", version=" + version + "]";
	}
}
