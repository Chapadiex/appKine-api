package com.akine.organization.domain;

import com.akine.organization.spi.ModoCobroPrevio;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * Como recibe el centro a sus pacientes. Hoy guarda una sola decision: si se cobra antes de
 * atender. La fila nace en la primera edicion; sin fila, el cobro previo esta apagado.
 */
@Entity
@Table(name = "organization_recepcion")
public class OrganizationRecepcion extends TimestampedEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "organization_id", nullable = false, updatable = false)
	private Long organizationId;

	@Enumerated(EnumType.STRING)
	@Column(name = "cobro_previo", nullable = false, length = 16)
	private ModoCobroPrevio cobroPrevio = ModoCobroPrevio.APAGADO;

	@Version
	@Column(name = "version", nullable = false)
	private long version;

	protected OrganizationRecepcion() {
	}

	public void cambiarCobroPrevio(ModoCobroPrevio modo) {
		this.cobroPrevio = modo;
	}

	public Long getOrganizationId() {
		return organizationId;
	}

	public ModoCobroPrevio getCobroPrevio() {
		return cobroPrevio;
	}

	public long getVersion() {
		return version;
	}
}
