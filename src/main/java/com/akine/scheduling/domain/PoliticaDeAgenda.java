package com.akine.scheduling.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;

/**
 * Lo que la sede decide sobre su agenda (V56). Hoy, cuantos sobreturnos admite una misma franja.
 *
 * <p>Una sede sin fila se comporta como "sin tope": la fila nace cuando alguien guarda la politica.
 */
@Entity
@Table(name = "politica_de_agenda")
public class PoliticaDeAgenda {

	/** El mismo limite que el CHECK de V56. */
	public static final int TOPE_MAXIMO = 20;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "organization_id", nullable = false, updatable = false)
	private Long organizationId;

	@Column(name = "consultorio_id", nullable = false, updatable = false)
	private Long consultorioId;

	/** {@code null} = sin tope; {@code 0} = la sede no admite sobreturnos. */
	@Column(name = "max_sobreturnos_por_franja")
	private Integer maxSobreturnosPorFranja;

	@Version
	@Column(name = "version", nullable = false)
	private long version;

	@Column(name = "actualizado_por_cuenta_id", nullable = false)
	private Long actualizadoPorCuentaId;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected PoliticaDeAgenda() {
		// Requerido por JPA.
	}

	public PoliticaDeAgenda(
			long organizationId, long consultorioId, Integer maxSobreturnosPorFranja, long cuentaId, Instant ahora) {
		this.organizationId = organizationId;
		this.consultorioId = consultorioId;
		this.createdAt = ahora;
		cambiar(maxSobreturnosPorFranja, cuentaId, ahora);
	}

	public void cambiar(Integer maxSobreturnosPorFranja, long cuentaId, Instant ahora) {
		if (maxSobreturnosPorFranja != null
				&& (maxSobreturnosPorFranja < 0 || maxSobreturnosPorFranja > TOPE_MAXIMO)) {
			throw new IllegalArgumentException(
					"El tope de sobreturnos por franja va de 0 a " + TOPE_MAXIMO);
		}
		this.maxSobreturnosPorFranja = maxSobreturnosPorFranja;
		this.actualizadoPorCuentaId = cuentaId;
		this.updatedAt = ahora;
	}

	public Long getId() {
		return id;
	}

	public Long getOrganizationId() {
		return organizationId;
	}

	public Long getConsultorioId() {
		return consultorioId;
	}

	public Integer getMaxSobreturnosPorFranja() {
		return maxSobreturnosPorFranja;
	}

	public long getVersion() {
		return version;
	}

	public Instant getUpdatedAt() {
		return updatedAt;
	}
}
