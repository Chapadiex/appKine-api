package com.akine.portal.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;

/** Un pedido de invitar a todos los pacientes vigentes de un centro. Lo avanza un job por tandas. */
@Entity
@Table(name = "portal_invitacion_en_bloque")
public class PortalInvitacionEnBloque extends MarcaTemporal {

	public static final String EN_CURSO = "EN_CURSO";
	public static final String TERMINADO = "TERMINADO";

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "organization_id", nullable = false, updatable = false)
	private Long organizationId;

	@Column(name = "estado", nullable = false, length = 16)
	private String estado;

	@Column(name = "ultimo_persona_id", nullable = false)
	private long ultimoPersonaId;

	@Column(name = "invitados", nullable = false)
	private int invitados;

	@Column(name = "salteados_sin_email", nullable = false)
	private int salteadosSinEmail;

	@Column(name = "salteados_sin_documento", nullable = false)
	private int salteadosSinDocumento;

	@Column(name = "salteados_otros", nullable = false)
	private int salteadosOtros;

	@Column(name = "pedido_por_account_id", nullable = false, updatable = false)
	private Long pedidoPorAccountId;

	@Column(name = "iniciado_en", nullable = false, updatable = false)
	private Instant iniciadoEn;

	@Column(name = "terminado_en")
	private Instant terminadoEn;

	@Version
	@Column(name = "version", nullable = false)
	private long version;

	protected PortalInvitacionEnBloque() {
		// Requerido por JPA.
	}

	public PortalInvitacionEnBloque(long organizationId, long pedidoPorAccountId, Instant ahora) {
		this.organizationId = organizationId;
		this.pedidoPorAccountId = pedidoPorAccountId;
		this.iniciadoEn = ahora;
		this.estado = EN_CURSO;
	}

	public void avanzar(long ultimoPersonaId) {
		this.ultimoPersonaId = ultimoPersonaId;
	}

	public void sumar(int invitados, int sinEmail, int sinDocumento, int otros) {
		this.invitados += invitados;
		this.salteadosSinEmail += sinEmail;
		this.salteadosSinDocumento += sinDocumento;
		this.salteadosOtros += otros;
	}

	public void contarInvitado() { invitados++; }
	public void contarSinEmail() { salteadosSinEmail++; }
	public void contarSinDocumento() { salteadosSinDocumento++; }
	public void contarOtro() { salteadosOtros++; }

	public void terminar(Instant ahora) {
		this.estado = TERMINADO;
		this.terminadoEn = ahora;
	}

	public boolean enCurso() {
		return EN_CURSO.equals(estado);
	}

	public Long getId() { return id; }
	public Long getOrganizationId() { return organizationId; }
	public String getEstado() { return estado; }
	public long getUltimoPersonaId() { return ultimoPersonaId; }
	public int getInvitados() { return invitados; }
	public int getSalteadosSinEmail() { return salteadosSinEmail; }
	public int getSalteadosSinDocumento() { return salteadosSinDocumento; }
	public int getSalteadosOtros() { return salteadosOtros; }
	public Long getPedidoPorAccountId() { return pedidoPorAccountId; }
	public Instant getIniciadoEn() { return iniciadoEn; }
	public Instant getTerminadoEn() { return terminadoEn; }
}
