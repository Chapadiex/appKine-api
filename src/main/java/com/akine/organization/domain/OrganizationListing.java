package com.akine.organization.domain;

import com.akine.organization.spi.Servicio;

import java.time.Instant;
import java.util.Set;

/**
 * Una fila del listado de organizaciones de la administracion de plataforma.
 *
 * <p>Es una proyeccion de lectura, no una entidad: junta la organizacion con su suscripcion y su
 * plan en una sola consulta. Lleva solo lo que la plataforma necesita para elegir un centro
 * —nombre, slug, estado, plan, alta y cobro— y nada que sea dato del centro: ni miembros, ni
 * sedes, ni consumo de limites, ni pacientes.
 */
public record OrganizationListing(
		long id,
		String name,
		String slug,
		SubscriptionStatus status,
		String planCode,
		String planName,
		Instant createdAt,
		Instant pruebaHasta,
		Instant pagadoHasta,
		boolean ia,
		Set<Servicio> servicios,
		Instant periodoDesde,
		Integer mesesDelPeriodo,
		String debitoAutomatico,
		boolean debitoConProblema,
		boolean iaPropia,
		boolean iaFaltaClave) {

	/** Sin debito automatico vivo (01/12/2026). */
	public static final String SIN_DEBITO = "NINGUNO";

	/** Con la contratacion y sin debito. */
	public OrganizationListing(long id, String name, String slug, SubscriptionStatus status, String planCode,
			String planName, Instant createdAt, Instant pruebaHasta, Instant pagadoHasta, boolean ia,
			Set<Servicio> servicios) {
		this(id, name, slug, status, planCode, planName, createdAt, pruebaHasta, pagadoHasta, ia, servicios,
				null, null, SIN_DEBITO, false, false, false);
	}

	/** La que arma la consulta; la IA, los servicios y el debito se completan despues, para toda la pagina junta. */
	public OrganizationListing(long id, String name, String slug, SubscriptionStatus status, String planCode,
			String planName, Instant createdAt, Instant pruebaHasta, Instant pagadoHasta) {
		this(id, name, slug, status, planCode, planName, createdAt, pruebaHasta, pagadoHasta, false, Set.of());
	}

	/** Con IA integrada, si todavia falta la clave de plataforma (para "requieren atencion"). */
	public OrganizationListing conIaFaltaClave(boolean faltaClave) {
		return new OrganizationListing(id, name, slug, status, planCode, planName, createdAt, pruebaHasta,
				pagadoHasta, ia, servicios, periodoDesde, mesesDelPeriodo, debitoAutomatico, debitoConProblema,
				iaPropia, faltaClave);
	}

	/** El nivel de IA es la key del centro (06/12/2026); {@code ia} sigue en true. */
	public OrganizationListing conIaPropia(boolean propia) {
		return new OrganizationListing(id, name, slug, status, planCode, planName, createdAt, pruebaHasta,
				pagadoHasta, ia, servicios, periodoDesde, mesesDelPeriodo, debitoAutomatico, debitoConProblema, propia, iaFaltaClave);
	}

	public OrganizationListing conDebito(String estado, boolean conProblema) {
		return new OrganizationListing(id, name, slug, status, planCode, planName, createdAt, pruebaHasta,
				pagadoHasta, ia, servicios, periodoDesde, mesesDelPeriodo, estado, conProblema, iaPropia, iaFaltaClave);
	}

	/** Sin control de cobro. */
	public OrganizationListing(long id, String name, String slug, SubscriptionStatus status, String planCode,
			String planName, Instant createdAt, Instant pruebaHasta) {
		this(id, name, slug, status, planCode, planName, createdAt, pruebaHasta, null, false, Set.of());
	}

	public OrganizationListing conContratacion(boolean tieneIa, Set<Servicio> contratados) {
		return new OrganizationListing(id, name, slug, status, planCode, planName, createdAt, pruebaHasta,
				pagadoHasta, tieneIa, contratados, periodoDesde, mesesDelPeriodo, debitoAutomatico, debitoConProblema, iaPropia, iaFaltaClave);
	}

	/** El periodo pagado vigente: desde cuando y por cuantos meses (el del ultimo cobro). */
	public OrganizationListing conPeriodo(Instant desde, Integer meses) {
		return new OrganizationListing(id, name, slug, status, planCode, planName, createdAt, pruebaHasta,
				pagadoHasta, ia, servicios, desde, meses, debitoAutomatico, debitoConProblema, iaPropia, iaFaltaClave);
	}
}
