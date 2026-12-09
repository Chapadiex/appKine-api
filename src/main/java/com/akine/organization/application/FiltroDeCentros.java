package com.akine.organization.application;

import com.akine.organization.spi.NivelIa;
import com.akine.organization.spi.Servicio;

/**
 * Filtros rapidos del listado de centros de la plataforma (01/12/2026): plan, servicio contratado y
 * adicional de IA. Cada uno en {@code null} no filtra.
 *
 * @param plan     codigo del plan
 * @param servicio servicio que el centro tiene contratado
 * @param ia       {@code true} con el adicional de IA, {@code false} sin el
 * @param nivelIa nivel de IA del centro ({@code NINGUNA} incluido)
 */
public record FiltroDeCentros(String plan, Servicio servicio, Boolean ia, NivelIa nivelIa) {

	/** Sin ningun filtro. */
	public static final FiltroDeCentros NINGUNO = new FiltroDeCentros(null, null, null, null);

	public FiltroDeCentros {
		plan = plan == null || plan.isBlank() ? null : plan.strip();
	}

	/** Si hay que recortar por lo contratado (servicio o IA), que vive fuera de la suscripcion. */
	public boolean porContratacion() {
		return servicio != null || ia != null || nivelIa != null;
	}
}
