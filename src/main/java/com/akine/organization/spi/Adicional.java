package com.akine.organization.spi;

import java.util.Collection;
import java.util.Set;

/**
 * Adicional que un centro suma a su contratacion (18/11/2026). Hoy solo la IA, en dos niveles
 * excluyentes (06/12/2026, docs/diseno/AKINE-ia-con-key-propia.md).
 */
public enum Adicional {
	/** IA integrada: asistente, evolucion, sugerencias, dictado y biblioteca con la IA de AKINE. */
	IA,
	/** IA con la key del centro: las mismas funciones, y la generacion de texto va por su proveedor. */
	IA_PROPIA;

	/** Si la contratacion incluye la IA en cualquiera de sus dos niveles. */
	public static boolean conIa(Set<Adicional> adicionales) {
		return adicionales.contains(IA) || adicionales.contains(IA_PROPIA);
	}

	/** El nivel de IA que resulta de los adicionales. */
	public static NivelIa nivelIa(Set<Adicional> adicionales) {
		if (adicionales.contains(IA_PROPIA)) {
			return NivelIa.PROPIA;
		}
		return adicionales.contains(IA) ? NivelIa.INTEGRADA : NivelIa.NINGUNA;
	}

	/**
	 * @throws NivelesDeIaExcluyentesException si vienen los dos niveles de IA a la vez
	 */
	public static void exigirExcluyentes(Collection<Adicional> adicionales) {
		if (adicionales != null && adicionales.contains(IA) && adicionales.contains(IA_PROPIA)) {
			throw new NivelesDeIaExcluyentesException();
		}
	}
}
