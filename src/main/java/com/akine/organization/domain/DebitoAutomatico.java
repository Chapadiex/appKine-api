package com.akine.organization.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;

/**
 * Debito automatico de la suscripcion con Mercado Pago (01/12/2026, V71,
 * docs/diseno/AKINE-debito-automatico.md). Una suscripcion de Mercado Pago (preapproval) por
 * centro. {@link #referencia} va en el {@code external_reference}. Nunca se borra: uno cancelado
 * queda como historia.
 *
 * <p>Las transiciones que no aplican devuelven {@code false} sin lanzar: las notificaciones de
 * Mercado Pago llegan repetidas y desordenadas.
 */
@Entity
@Table(name = "debito_automatico")
@DynamicUpdate
public class DebitoAutomatico extends TimestampedEntity {

	/** Un debito que no se autorizo en este plazo se cancela y deja volver a intentar (§4.1). */
	public static final Duration VIGENCIA_PENDIENTE = Duration.ofHours(24);

	/** Un monto que no se pudo fijar en Mercado Pago en este plazo es un problema visible (§5.5). */
	public static final Duration PROBLEMA_DE_MONTO = Duration.ofHours(24);

	private static final int MOTIVO_MAXIMO = 200;

	private static final int ESTADO_MP_MAXIMO = 40;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "referencia", nullable = false, updatable = false)
	private UUID referencia;

	@Column(name = "organization_id", nullable = false, updatable = false)
	private long organizationId;

	@Column(name = "subscription_id", nullable = false, updatable = false)
	private long subscriptionId;

	@Enumerated(EnumType.STRING)
	@Column(name = "estado", nullable = false, length = 16)
	private EstadoDeDebito estado;

	@Column(name = "preapproval_id", length = 64)
	private String preapprovalId;

	@Column(name = "init_point", length = 500)
	private String initPoint;

	@Column(name = "email_pagador", nullable = false, length = 254, updatable = false)
	private String emailPagador;

	@Column(name = "monto_ars", nullable = false, precision = 12, scale = 2)
	private BigDecimal montoArs;

	@Column(name = "monto_usd", nullable = false, precision = 12, scale = 2)
	private BigDecimal montoUsd;

	@Column(name = "ars_por_usd", nullable = false, precision = 12, scale = 2)
	private BigDecimal arsPorUsd;

	@Column(name = "monto_pendiente_ars", precision = 12, scale = 2)
	private BigDecimal montoPendienteArs;

	@Column(name = "monto_pendiente_desde")
	private Instant montoPendienteDesde;

	@Column(name = "cancelacion_pendiente", nullable = false)
	private boolean cancelacionPendiente;

	@Column(name = "estado_mp", length = 40)
	private String estadoMp;

	@Column(name = "motivo_cancelacion", length = 200)
	private String motivoCancelacion;

	@Column(name = "idempotency_key", nullable = false, length = 100, updatable = false)
	private String idempotencyKey;

	@Column(name = "creado_por", nullable = false, updatable = false)
	private long creadoPor;

	@Column(name = "autorizado_en")
	private Instant autorizadoEn;

	@Column(name = "cancelado_en")
	private Instant canceladoEn;

	@Column(name = "cancelado_por")
	private Long canceladoPor;

	@Version
	@Column(name = "version", nullable = false)
	private long version;

	protected DebitoAutomatico() {
		// Requerido por JPA.
	}

	public DebitoAutomatico(long organizationId, long subscriptionId, String emailPagador, BigDecimal montoArs,
			BigDecimal montoUsd, BigDecimal arsPorUsd, String idempotencyKey, long creadoPor) {
		if (montoArs == null || montoArs.signum() <= 0 || montoUsd == null || montoUsd.signum() <= 0
				|| arsPorUsd == null || arsPorUsd.signum() <= 0) {
			throw new IllegalArgumentException("El monto del debito tiene que ser mayor a cero");
		}
		this.referencia = UUID.randomUUID();
		this.organizationId = organizationId;
		this.subscriptionId = subscriptionId;
		this.estado = EstadoDeDebito.PENDIENTE;
		this.emailPagador = emailPagador;
		this.montoArs = montoArs;
		this.montoUsd = montoUsd;
		this.arsPorUsd = arsPorUsd;
		this.idempotencyKey = idempotencyKey;
		this.creadoPor = creadoPor;
	}

	/** Mercado Pago creo la suscripcion: queda esperando la autorizacion del centro. */
	public void creadoEnMercadoPago(String preapprovalId, String initPoint) {
		this.preapprovalId = preapprovalId;
		this.initPoint = initPoint;
	}

	public boolean autorizar(String estadoMp, Instant ahora) {
		if (estado == EstadoDeDebito.CANCELADO || estado == EstadoDeDebito.AUTORIZADO) {
			return false;
		}
		boolean primeraVez = autorizadoEn == null;
		this.estado = EstadoDeDebito.AUTORIZADO;
		this.estadoMp = recortar(estadoMp, ESTADO_MP_MAXIMO);
		if (primeraVez) {
			this.autorizadoEn = ahora;
		}
		return true;
	}

	public boolean pausar(String estadoMp) {
		if (estado != EstadoDeDebito.AUTORIZADO) {
			return false;
		}
		this.estado = EstadoDeDebito.PAUSADO;
		this.estadoMp = recortar(estadoMp, ESTADO_MP_MAXIMO);
		return true;
	}

	/** Cancela; {@code porCuenta} es nulo cuando lo cancela Mercado Pago o el sistema. */
	public boolean cancelar(String motivo, Long porCuenta, Instant ahora) {
		if (estado == EstadoDeDebito.CANCELADO) {
			this.cancelacionPendiente = false;
			return false;
		}
		this.estado = EstadoDeDebito.CANCELADO;
		this.motivoCancelacion = recortar(motivo, MOTIVO_MAXIMO);
		this.canceladoPor = porCuenta;
		this.canceladoEn = ahora;
		this.cancelacionPendiente = false;
		this.montoPendienteArs = null;
		this.montoPendienteDesde = null;
		return true;
	}

	/** Mercado Pago confirmo este monto mensual. */
	public void fijarMonto(BigDecimal ars, BigDecimal usd, BigDecimal arsPorUsd) {
		this.montoArs = ars;
		this.montoUsd = usd;
		this.arsPorUsd = arsPorUsd;
		this.montoPendienteArs = null;
		this.montoPendienteDesde = null;
	}

	/** El monto nuevo no se pudo fijar en Mercado Pago: se reintenta en la proxima vuelta. */
	public void marcarMontoPendiente(BigDecimal ars, Instant ahora) {
		if (montoPendienteArs == null || montoPendienteArs.compareTo(ars) != 0) {
			this.montoPendienteDesde = ahora;
		}
		this.montoPendienteArs = ars;
	}

	public void marcarCancelacionPendiente(String motivo) {
		this.cancelacionPendiente = true;
		this.motivoCancelacion = recortar(motivo, MOTIVO_MAXIMO);
	}

	public void estadoMp(String estadoMp) {
		this.estadoMp = recortar(estadoMp, ESTADO_MP_MAXIMO);
	}

	/** Problema visible para la plataforma: monto sin fijar hace mas de 24 h o cancelacion trabada. */
	public boolean conProblema(Instant ahora) {
		return cancelacionPendiente
				|| (montoPendienteDesde != null && montoPendienteDesde.plus(PROBLEMA_DE_MONTO).isBefore(ahora));
	}

	private static String recortar(String texto, int maximo) {
		if (texto == null) {
			return null;
		}
		return texto.length() <= maximo ? texto : texto.substring(0, maximo);
	}

	public Long getId() { return id; }
	public UUID getReferencia() { return referencia; }
	public long getOrganizationId() { return organizationId; }
	public long getSubscriptionId() { return subscriptionId; }
	public EstadoDeDebito getEstado() { return estado; }
	public String getPreapprovalId() { return preapprovalId; }
	public String getInitPoint() { return initPoint; }
	public String getEmailPagador() { return emailPagador; }
	public BigDecimal getMontoArs() { return montoArs; }
	public BigDecimal getMontoUsd() { return montoUsd; }
	public BigDecimal getArsPorUsd() { return arsPorUsd; }
	public BigDecimal getMontoPendienteArs() { return montoPendienteArs; }
	public Instant getMontoPendienteDesde() { return montoPendienteDesde; }
	public boolean isCancelacionPendiente() { return cancelacionPendiente; }
	public String getEstadoMp() { return estadoMp; }
	public String getMotivoCancelacion() { return motivoCancelacion; }
	public String getIdempotencyKey() { return idempotencyKey; }
	public long getCreadoPor() { return creadoPor; }
	public Instant getAutorizadoEn() { return autorizadoEn; }
	public Instant getCanceladoEn() { return canceladoEn; }
	public Long getCanceladoPor() { return canceladoPor; }
	public long getVersion() { return version; }
}
