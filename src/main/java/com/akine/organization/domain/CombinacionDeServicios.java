package com.akine.organization.domain;

import com.akine.organization.spi.Servicio;

import java.util.Set;

/**
 * Con que servicios se contrata un plan: cada combinacion tiene su precio (28/11/2026,
 * docs/diseno/AKINE-pago-mercadopago.md §16).
 */
public enum CombinacionDeServicios {
	/** Solo actividades y clases. */
	ACTIVIDADES,
	/** Solo kinesiologia y rehabilitacion. */
	KINESIOLOGIA,
	/** Los dos servicios. */
	AMBOS;

	/**
	 * La combinacion de lo contratado.
	 *
	 * @throws IllegalArgumentException si no hay ningun servicio
	 */
	public static CombinacionDeServicios de(Set<Servicio> servicios) {
		boolean kinesiologia = servicios.contains(Servicio.KINESIOLOGIA);
		boolean actividades = servicios.contains(Servicio.ACTIVIDADES);
		if (kinesiologia && actividades) {
			return AMBOS;
		}
		if (kinesiologia) {
			return KINESIOLOGIA;
		}
		if (actividades) {
			return ACTIVIDADES;
		}
		throw new IllegalArgumentException("La contratacion no tiene ningun servicio");
	}
}
