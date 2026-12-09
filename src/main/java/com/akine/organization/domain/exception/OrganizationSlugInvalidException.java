package com.akine.organization.domain.exception;

import com.akine.platform.spi.tenant.ReglasDeSlug;

/**
 * El slug pedido para la organizacion no cumple el formato o es un subdominio reservado
 * (docs/diseno/multitenant-subdominios.md §3.1).
 *
 * <p>400 y no 409: no choca con ningun dato, esta mal escrito o pide un nombre que nunca va a ser
 * de un tenant. El motivo viaja en el cuerpo ({@code INVALIDO} o {@code RESERVADO}) para que la
 * pantalla diga que corregir; el slug no, por la misma razon que en
 * {@link OrganizationSlugTakenException}.
 */
public class OrganizationSlugInvalidException extends RuntimeException {

	private final transient String slug;
	private final ReglasDeSlug.Evaluacion motivo;

	public OrganizationSlugInvalidException(String slug, ReglasDeSlug.Evaluacion motivo) {
		super(motivo == ReglasDeSlug.Evaluacion.RESERVADO
				? "El identificador del centro es un nombre reservado"
				: "El identificador del centro no tiene un formato valido");
		this.slug = slug;
		this.motivo = motivo;
	}

	/** Para el log. */
	public String getSlug() {
		return slug;
	}

	/** {@code INVALIDO} o {@code RESERVADO}. */
	public ReglasDeSlug.Evaluacion getMotivo() {
		return motivo;
	}
}
