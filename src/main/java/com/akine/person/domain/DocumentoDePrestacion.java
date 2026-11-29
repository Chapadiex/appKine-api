package com.akine.person.domain;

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
 * El vinculo entre un documento de la obra social y la prestacion que respalda (RQ-REC-09..13).
 *
 * <p><b>El archivo no esta aca.</b> Vive una sola vez en {@link AdjuntoAdministrativo}, y por eso
 * tambien aparece entre los documentos del paciente. Esta fila dice a que turno, sesion, orden o
 * autorizacion pertenece.
 *
 * <p>{@code turnoId} y {@code sesionId} son ids de otros modulos (scheduling y encounter): no
 * llevan FK ni se validan aca. La baja es logica y quita <b>el vinculo</b>; el adjunto queda en el
 * legajo.
 */
@Entity
@Table(name = "documento_prestacion")
public class DocumentoDePrestacion extends MarcaTemporal {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "organization_id", nullable = false, updatable = false)
	private Long organizationId;

	@Column(name = "persona_id", nullable = false, updatable = false)
	private Long personaId;

	@Column(name = "adjunto_id", nullable = false, updatable = false)
	private Long adjuntoId;

	@Enumerated(EnumType.STRING)
	@Column(name = "tipo", nullable = false, updatable = false, length = 32)
	private TipoDocumentoDePrestacion tipo;

	@Column(name = "oficial", nullable = false)
	private boolean oficial = true;

	@Column(name = "turno_id", updatable = false)
	private Long turnoId;

	@Column(name = "sesion_id", updatable = false)
	private Long sesionId;

	@Column(name = "orden_id", updatable = false)
	private Long ordenId;

	@Column(name = "autorizacion_id", updatable = false)
	private Long autorizacionId;

	@Column(name = "cargado_por", nullable = false, updatable = false)
	private Long cargadoPor;

	@Column(name = "cargado_en", nullable = false, updatable = false)
	private Instant cargadoEn;

	@Column(name = "active", nullable = false)
	private boolean active = true;

	@Column(name = "deleted_at")
	private Instant deletedAt;

	@Column(name = "deactivation_reason", length = 280)
	private String deactivationReason;

	@Version
	@Column(name = "version", nullable = false)
	private long version;

	protected DocumentoDePrestacion() {
		// JPA.
	}

	@SuppressWarnings("checkstyle:ParameterNumber")
	public DocumentoDePrestacion(
			Long organizationId,
			Long personaId,
			Long adjuntoId,
			TipoDocumentoDePrestacion tipo,
			Long turnoId,
			Long sesionId,
			Long ordenId,
			Long autorizacionId,
			Long cargadoPor,
			Instant cargadoEn) {

		this.organizationId =
				exigirNoNulo(organizationId, "El documento pertenece siempre a una organizacion");
		this.personaId = exigirNoNulo(personaId, "El documento es siempre de una persona");
		this.adjuntoId = exigirNoNulo(adjuntoId, "El documento apunta siempre a un adjunto");
		this.tipo = exigirNoNulo(tipo, "El documento declara siempre su tipo");
		if (turnoId == null && sesionId == null && ordenId == null && autorizacionId == null) {
			throw new IllegalArgumentException(
					"El documento se adjunta a un turno, una sesion, una orden o una autorizacion");
		}
		this.turnoId = turnoId;
		this.sesionId = sesionId;
		this.ordenId = ordenId;
		this.autorizacionId = autorizacionId;
		this.cargadoPor = exigirNoNulo(cargadoPor, "La carga registra siempre a su actor");
		this.cargadoEn = exigirNoNulo(cargadoEn, "La carga registra siempre su instante");
		this.oficial = true;
		this.active = true;
	}

	/** Quita el vinculo. El adjunto sigue en el legajo del paciente. */
	public void deactivate(Instant occurredAt, String reason) {
		if (reason == null || reason.isBlank()) {
			throw new IllegalArgumentException(
					"Quitar el documento de una prestacion exige un motivo declarado");
		}
		this.active = false;
		this.deletedAt = occurredAt;
		this.deactivationReason = reason.strip();
	}

	public boolean isVigente() {
		return active && deletedAt == null;
	}

	/** Si ya es el documento de ese turno y esa sesion: la idempotencia del adjuntar. */
	public boolean esDe(Long turnoId, Long sesionId) {
		return Objects.equals(this.turnoId, turnoId) && Objects.equals(this.sesionId, sesionId);
	}

	private static <T> T exigirNoNulo(T valor, String mensaje) {
		if (valor == null) {
			throw new IllegalArgumentException(mensaje);
		}
		return valor;
	}

	public Long getId() {
		return id;
	}

	public Long getOrganizationId() {
		return organizationId;
	}

	public Long getPersonaId() {
		return personaId;
	}

	public Long getAdjuntoId() {
		return adjuntoId;
	}

	public TipoDocumentoDePrestacion getTipo() {
		return tipo;
	}

	public boolean isOficial() {
		return oficial;
	}

	public Long getTurnoId() {
		return turnoId;
	}

	public Long getSesionId() {
		return sesionId;
	}

	public Long getOrdenId() {
		return ordenId;
	}

	public Long getAutorizacionId() {
		return autorizacionId;
	}

	public Long getCargadoPor() {
		return cargadoPor;
	}

	public Instant getCargadoEn() {
		return cargadoEn;
	}

	public boolean isActive() {
		return active;
	}

	public Instant getDeletedAt() {
		return deletedAt;
	}

	public String getDeactivationReason() {
		return deactivationReason;
	}

	public long getVersion() {
		return version;
	}
}
