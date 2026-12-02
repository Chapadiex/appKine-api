package com.akine.organization.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * Un monto mensual que Mercado Pago confirmo para un debito (V68, diseno §4.2). Append-only: valida
 * los cobros (uno con el monto anterior a un cambio es valido) y muestra la historia.
 */
@Entity
@Table(name = "debito_automatico_monto")
public class DebitoAutomaticoMonto {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "organization_id", nullable = false, updatable = false)
	private long organizationId;

	@Column(name = "debito_id", nullable = false, updatable = false)
	private long debitoId;

	@Column(name = "monto_ars", nullable = false, precision = 12, scale = 2, updatable = false)
	private BigDecimal montoArs;

	@Column(name = "monto_usd", nullable = false, precision = 12, scale = 2, updatable = false)
	private BigDecimal montoUsd;

	@Column(name = "ars_por_usd", nullable = false, precision = 12, scale = 2, updatable = false)
	private BigDecimal arsPorUsd;

	@Column(name = "fijado_en", nullable = false, updatable = false)
	private Instant fijadoEn;

	protected DebitoAutomaticoMonto() {
		// Requerido por JPA.
	}

	public DebitoAutomaticoMonto(DebitoAutomatico debito, Instant fijadoEn) {
		this.organizationId = debito.getOrganizationId();
		this.debitoId = debito.getId();
		this.montoArs = debito.getMontoArs();
		this.montoUsd = debito.getMontoUsd();
		this.arsPorUsd = debito.getArsPorUsd();
		this.fijadoEn = fijadoEn;
	}

	public Long getId() { return id; }
	public long getOrganizationId() { return organizationId; }
	public BigDecimal getArsPorUsd() { return arsPorUsd; }
	public long getDebitoId() { return debitoId; }
	public BigDecimal getMontoArs() { return montoArs; }
	public BigDecimal getMontoUsd() { return montoUsd; }
	public Instant getFijadoEn() { return fijadoEn; }
}
