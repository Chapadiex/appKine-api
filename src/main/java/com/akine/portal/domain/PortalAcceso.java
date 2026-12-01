package com.akine.portal.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.util.Objects;

/**
 * El vinculo entre una persona del padron y la cuenta con la que entra al portal.
 *
 * <p>Es la unica fuente de "que persona es esta cuenta": la API del portal nunca recibe un
 * {@code personaId}, lo resuelve desde aca (diseno §5.4).
 */
@Entity
@Table(name = "portal_acceso")
public class PortalAcceso extends MarcaTemporal {

	/** Documentos errados que cancelan la invitacion. */
	public static final int MAXIMO_DE_INTENTOS = 5;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "organization_id", nullable = false, updatable = false)
	private Long organizationId;

	@Column(name = "persona_id", nullable = false, updatable = false)
	private Long personaId;

	@Column(name = "email_normalizado", nullable = false, length = 320)
	private String emailNormalizado;

	@Enumerated(EnumType.STRING)
	@Column(name = "estado", nullable = false, length = 16)
	private EstadoDeAcceso estado;

	@Column(name = "invitacion_id")
	private Long invitacionId;

	@Column(name = "account_id")
	private Long accountId;

	@Column(name = "membership_id")
	private Long membershipId;

	@Column(name = "intentos_fallidos", nullable = false)
	private int intentosFallidos;

	@Column(name = "invitado_por_account_id", nullable = false)
	private Long invitadoPorAccountId;

	@Column(name = "invitado_en", nullable = false)
	private Instant invitadoEn;

	@Column(name = "activo_desde")
	private Instant activoDesde;

	@Column(name = "revocado_por_account_id")
	private Long revocadoPorAccountId;

	@Column(name = "revocado_en")
	private Instant revocadoEn;

	@Column(name = "revocado_motivo", length = 280)
	private String revocadoMotivo;

	@Version
	@Column(name = "version", nullable = false)
	private long version;

	protected PortalAcceso() {
		// Requerido por JPA.
	}

	public static PortalAcceso invitar(long organizationId, long personaId, String email,
			long invitacionId, long actorAccountId, Instant ahora) {
		PortalAcceso acceso = new PortalAcceso();
		acceso.organizationId = organizationId;
		acceso.personaId = personaId;
		acceso.emailNormalizado = Objects.requireNonNull(email, "email");
		acceso.estado = EstadoDeAcceso.INVITADO;
		acceso.invitacionId = invitacionId;
		acceso.invitadoPorAccountId = actorAccountId;
		acceso.invitadoEn = Objects.requireNonNull(ahora, "ahora");
		return acceso;
	}

	public void reinvitar(long nuevaInvitacionId, long actorAccountId, Instant ahora) {
		exigir(EstadoDeAcceso.INVITADO);
		this.invitacionId = nuevaInvitacionId;
		this.invitadoPorAccountId = actorAccountId;
		this.invitadoEn = ahora;
		this.intentosFallidos = 0;
	}

	public void activar(long accountId, long membershipId, Instant ahora) {
		exigir(EstadoDeAcceso.INVITADO);
		this.estado = EstadoDeAcceso.ACTIVO;
		this.accountId = accountId;
		this.membershipId = membershipId;
		this.activoDesde = ahora;
	}

	public void revocar(long actorAccountId, String motivo, Instant ahora) {
		if (motivo == null || motivo.isBlank()) {
			throw new IllegalArgumentException("Revocar el acceso al portal exige un motivo");
		}
		if (estado == EstadoDeAcceso.REVOCADO) {
			return;
		}
		this.estado = EstadoDeAcceso.REVOCADO;
		this.revocadoPorAccountId = actorAccountId;
		this.revocadoEn = ahora;
		this.revocadoMotivo = motivo.strip();
	}

	/** Suma un documento errado y devuelve cuantos van. */
	public int registrarIntentoFallido() {
		return ++intentosFallidos;
	}

	public boolean agotoLosIntentos() {
		return intentosFallidos >= MAXIMO_DE_INTENTOS;
	}

	public boolean estaVivo() {
		return estado != EstadoDeAcceso.REVOCADO;
	}

	private void exigir(EstadoDeAcceso esperado) {
		if (estado != esperado) {
			throw new IllegalStateException("El acceso al portal esta " + estado + ", no " + esperado);
		}
	}

	public Long getId() { return id; }
	public Long getOrganizationId() { return organizationId; }
	public Long getPersonaId() { return personaId; }
	public String getEmailNormalizado() { return emailNormalizado; }
	public EstadoDeAcceso getEstado() { return estado; }
	public Long getInvitacionId() { return invitacionId; }
	public Long getAccountId() { return accountId; }
	public Long getMembershipId() { return membershipId; }
	public int getIntentosFallidos() { return intentosFallidos; }
	public Long getInvitadoPorAccountId() { return invitadoPorAccountId; }
	public Instant getInvitadoEn() { return invitadoEn; }
	public Instant getActivoDesde() { return activoDesde; }
	public Instant getRevocadoEn() { return revocadoEn; }
	public String getRevocadoMotivo() { return revocadoMotivo; }
	public long getVersion() { return version; }
}
