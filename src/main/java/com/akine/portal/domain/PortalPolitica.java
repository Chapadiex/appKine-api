package com.akine.portal.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * Reglas del portal de un centro. Sin fila valen {@link #porDefecto(long)}: portal apagado.
 */
@Entity
@Table(name = "portal_politica")
public class PortalPolitica extends MarcaTemporal {

	@Id
	@Column(name = "organization_id", nullable = false, updatable = false)
	private Long organizationId;

	@Column(name = "habilitado", nullable = false)
	private boolean habilitado;

	@Column(name = "invitar_al_activar", nullable = false)
	private boolean invitarAlActivar;

	@Column(name = "anticipacion_minima_horas", nullable = false)
	private int anticipacionMinimaHoras;

	@Column(name = "cancelacion_hasta_horas", nullable = false)
	private int cancelacionHastaHoras;

	@Column(name = "max_turnos_futuros", nullable = false)
	private int maxTurnosFuturos;

	@Column(name = "dias_hacia_adelante", nullable = false)
	private int diasHaciaAdelante;

	@Version
	@Column(name = "version", nullable = false)
	private Long version;

	protected PortalPolitica() {
		// Requerido por JPA.
	}

	/** Politica sin persistir. {@code version} nula: JPA la trata como nueva al guardarla. */
	public static PortalPolitica porDefecto(long organizationId) {
		PortalPolitica p = new PortalPolitica();
		p.organizationId = organizationId;
		p.habilitado = false;
		p.invitarAlActivar = true;
		p.anticipacionMinimaHoras = 2;
		p.cancelacionHastaHoras = 24;
		p.maxTurnosFuturos = 3;
		p.diasHaciaAdelante = 30;
		return p;
	}

	public void cambiar(boolean habilitado, boolean invitarAlActivar, int anticipacionMinimaHoras,
			int cancelacionHastaHoras, int maxTurnosFuturos, int diasHaciaAdelante) {
		exigirRango("anticipacionMinimaHoras", anticipacionMinimaHoras, 0, 168);
		exigirRango("cancelacionHastaHoras", cancelacionHastaHoras, 0, 168);
		exigirRango("maxTurnosFuturos", maxTurnosFuturos, 1, 20);
		exigirRango("diasHaciaAdelante", diasHaciaAdelante, 1, 180);
		this.habilitado = habilitado;
		this.invitarAlActivar = invitarAlActivar;
		this.anticipacionMinimaHoras = anticipacionMinimaHoras;
		this.cancelacionHastaHoras = cancelacionHastaHoras;
		this.maxTurnosFuturos = maxTurnosFuturos;
		this.diasHaciaAdelante = diasHaciaAdelante;
	}

	/** Si al activar un perfil de paciente corresponde invitar solo. */
	public boolean invitaAlActivar() {
		return habilitado && invitarAlActivar;
	}

	private static void exigirRango(String campo, int valor, int min, int max) {
		if (valor < min || valor > max) {
			throw new IllegalArgumentException(campo + " debe estar entre " + min + " y " + max);
		}
	}

	public Long getOrganizationId() { return organizationId; }
	public boolean isHabilitado() { return habilitado; }
	public boolean isInvitarAlActivar() { return invitarAlActivar; }
	public int getAnticipacionMinimaHoras() { return anticipacionMinimaHoras; }
	public int getCancelacionHastaHoras() { return cancelacionHastaHoras; }
	public int getMaxTurnosFuturos() { return maxTurnosFuturos; }
	public int getDiasHaciaAdelante() { return diasHaciaAdelante; }
	/** 0 para la politica por defecto, que todavia no tiene fila. */
	public long getVersion() { return version == null ? 0 : version; }
}
