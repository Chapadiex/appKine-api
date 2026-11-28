package com.akine.billing.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Una retencion o un descuento que la obra social aplico sobre una liquidacion (V59, RQ-LIQ-05).
 *
 * <p><b>No es un debito.</b> El debito dice "esta prestacion no la reconozco" y la devuelve para
 * presentarla otra vez. La retencion dice "te pago, pero te descuento impuestos o gastos": la
 * prestacion queda paga y la diferencia es un costo del centro. Por eso va contra la liquidacion y
 * no contra un renglon, y no libera ninguna obligacion.
 *
 * <p>Solo se agrega: no hay edicion ni borrado, igual que el pago.
 */
@Entity
@Table(name = "presentacion_ajuste")
public class PresentacionAjuste {

	/** Por que la obra social pago menos sin desconocer la prestacion. */
	public enum Tipo {
		/** Impuestos retenidos en el pago (ganancias, ingresos brutos y similares). */
		RETENCION,
		/** Gastos administrativos, bonificaciones u otro descuento pactado. */
		DESCUENTO
	}

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "organization_id", nullable = false, updatable = false)
	private Long organizationId;

	@Column(name = "consultorio_id", nullable = false, updatable = false)
	private Long consultorioId;

	@Column(name = "presentacion_id", nullable = false, updatable = false)
	private Long presentacionId;

	@Enumerated(EnumType.STRING)
	@Column(name = "tipo", nullable = false, length = 16, updatable = false)
	private Tipo tipo;

	@Column(name = "importe", nullable = false, precision = 12, scale = 2, updatable = false)
	private BigDecimal importe;

	@Column(name = "motivo", nullable = false, length = 280, updatable = false)
	private String motivo;

	@Column(name = "registrado_en", nullable = false, updatable = false)
	private Instant registradoEn;

	@Column(name = "registrado_por_cuenta_id", nullable = false, updatable = false)
	private Long registradoPorCuentaId;

	protected PresentacionAjuste() {
		// Requerido por JPA.
	}

	@SuppressWarnings("checkstyle:ParameterNumber")
	public PresentacionAjuste(
			long organizationId, long consultorioId, long presentacionId, Tipo tipo, BigDecimal importe,
			String motivo, Instant registradoEn, long registradoPorCuentaId) {

		if (tipo == null) {
			throw new IllegalArgumentException("El tipo de ajuste es obligatorio");
		}
		if (importe == null || importe.signum() <= 0) {
			throw new IllegalArgumentException("Un ajuste se registra por un importe positivo: " + importe);
		}
		if (motivo == null || motivo.isBlank()) {
			throw new IllegalArgumentException("El motivo del ajuste es obligatorio");
		}
		this.organizationId = organizationId;
		this.consultorioId = consultorioId;
		this.presentacionId = presentacionId;
		this.tipo = tipo;
		this.importe = importe;
		this.motivo = motivo.strip();
		this.registradoEn = registradoEn;
		this.registradoPorCuentaId = registradoPorCuentaId;
	}

	public Long getId() {
		return id;
	}

	public Long getPresentacionId() {
		return presentacionId;
	}

	public Tipo getTipo() {
		return tipo;
	}

	public BigDecimal getImporte() {
		return importe;
	}

	public String getMotivo() {
		return motivo;
	}

	public Instant getRegistradoEn() {
		return registradoEn;
	}
}
