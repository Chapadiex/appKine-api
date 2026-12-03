package com.akine.contracting.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;

/**
 * El arancel de una practica para la organizacion, y el servicio al que pertenece (V65).
 *
 * <p>Uno por practica, igual en todas las sedes. Vive aparte de {@code practica} porque hay
 * practicas globales, compartidas por todos los centros, y el precio es de cada uno.
 *
 * <p>Es el valor ACTUAL: cambiarlo recalcula los coseguros de aca en adelante, y no toca lo ya
 * atendido, que guardo su copia.
 */
@Entity
@Table(name = "practica_arancel")
public class PracticaArancel extends MarcaTemporal {

	private static final int DECIMALES = 2;
	private static final String MONEDA = "ARS";

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "organization_id", nullable = false, updatable = false)
	private Long organizationId;

	@Column(name = "practica_id", nullable = false, updatable = false)
	private Long practicaId;

	/** {@code null} desde V72: el arancel es de la practica y el servicio ya no se pide. */
	@Column(name = "servicio_id")
	private Long servicioId;

	@Column(name = "importe", nullable = false, precision = 12, scale = 2)
	private BigDecimal importe;

	@Column(name = "moneda", nullable = false, length = 3)
	private String moneda = MONEDA;

	@Version
	@Column(name = "version", nullable = false)
	private long version;

	protected PracticaArancel() {
		// Requerido por JPA.
	}

	public PracticaArancel(long organizationId, long practicaId, Long servicioId, BigDecimal importe) {
		this.organizationId = organizationId;
		this.practicaId = practicaId;
		definir(servicioId, importe);
	}

	public void definir(Long servicioId, BigDecimal importe) {
		if (importe == null) {
			throw new IllegalArgumentException("El arancel de la práctica es obligatorio");
		}
		if (importe.signum() < 0) {
			throw new IllegalArgumentException("El arancel no puede ser negativo");
		}
		if (importe.stripTrailingZeros().scale() > DECIMALES) {
			throw new IllegalArgumentException("El arancel admite hasta 2 decimales");
		}
		this.servicioId = servicioId;
		this.importe = importe;
	}

	public Long getId() {
		return id;
	}

	public Long getOrganizationId() {
		return organizationId;
	}

	public Long getPracticaId() {
		return practicaId;
	}

	public Long getServicioId() {
		return servicioId;
	}

	public BigDecimal getImporte() {
		return importe;
	}

	public String getMoneda() {
		return moneda;
	}

	public long getVersion() {
		return version;
	}
}
