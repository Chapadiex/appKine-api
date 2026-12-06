package com.akine.organization.domain;

import com.akine.organization.spi.Adicional;
import com.akine.organization.spi.Servicio;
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
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

/**
 * Intento de pago de la suscripcion con Mercado Pago (27/11/2026, V62, spec §5).
 *
 * <p>Congela la contratacion y la cotizacion al crearse (montos en dolares, el tipo de cambio y
 * el total en pesos que se cobra, spec §16): lo que se cobra es lo que se cotizo,
 * aunque despues cambien los precios. {@link #referencia} es el id publico (va en el
 * {@code external_reference} de la preferencia y en las URL); {@link #id} es interno. Nunca se borra.
 */
@Entity
@Table(name = "intento_de_pago")
public class IntentoDePago extends TimestampedEntity {

	/** La preferencia de Mercado Pago vence a las 48 h; un CREADO sin novedades queda VENCIDO. */
	public static final Duration VIGENCIA = Duration.ofHours(48);

	public static final String MONEDA = "ARS";

	private static final int DETALLE_MAXIMO = 200;

	private static final int ESTADO_MP_MAXIMO = 40;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "referencia", nullable = false, updatable = false)
	private UUID referencia;

	@Enumerated(EnumType.STRING)
	@Column(name = "origen", nullable = false, length = 10, updatable = false)
	private OrigenDeIntento origen;

	/** Nulo en un intento {@link OrigenDeIntento#COMPRA} hasta que se acredita (tramo B). */
	@Column(name = "organization_id")
	private Long organizationId;

	@Column(name = "subscription_id")
	private Long subscriptionId;

	@Column(name = "plan_code", nullable = false, length = 40, updatable = false)
	private String planCode;

	@Column(name = "kinesiologia", nullable = false, updatable = false)
	private boolean kinesiologia;

	@Column(name = "actividades", nullable = false, updatable = false)
	private boolean actividades;

	@Column(name = "ia", nullable = false, updatable = false)
	private boolean ia;

	/** IA con la key del centro (V78); excluyente con {@link #ia}. */
	@Column(name = "ia_propia", nullable = false, updatable = false)
	private boolean iaPropia;

	@Column(name = "meses", nullable = false, updatable = false)
	private int meses;

	@Column(name = "monto_mensual_usd", nullable = false, precision = 12, scale = 2, updatable = false)
	private BigDecimal montoMensualUsd;

	@Column(name = "porcentaje_descuento", nullable = false, precision = 5, scale = 2, updatable = false)
	private BigDecimal porcentajeDescuento;

	@Column(name = "total_usd", nullable = false, precision = 12, scale = 2, updatable = false)
	private BigDecimal totalUsd;

	/** Tipo de cambio congelado: se cobra lo cotizado aunque cambie mientras el centro paga. */
	@Column(name = "ars_por_usd", nullable = false, precision = 12, scale = 2, updatable = false)
	private BigDecimal arsPorUsd;

	@Column(name = "total", nullable = false, precision = 12, scale = 2, updatable = false)
	private BigDecimal total;

	@Column(name = "moneda", nullable = false, length = 3, updatable = false)
	private String moneda;

	@Enumerated(EnumType.STRING)
	@Column(name = "estado", nullable = false, length = 16)
	private EstadoDeIntento estado;

	@Column(name = "motivo_revision", length = 200)
	private String motivoRevision;

	@Column(name = "preferencia_id", length = 100)
	private String preferenciaId;

	@Column(name = "init_point", length = 500)
	private String initPoint;

	@Column(name = "pago_mp_id", length = 40)
	private String pagoMpId;

	@Column(name = "estado_mp", length = 40)
	private String estadoMp;

	@Column(name = "detalle_estado_mp", length = 200)
	private String detalleEstadoMp;

	@Column(name = "cobro_id")
	private Long cobroId;

	@Column(name = "idempotency_key", nullable = false, length = 100, updatable = false)
	private String idempotencyKey;

	/** SHA-256 del pedido de una compra directa: la misma clave con otro pedido es 409. */
	@Column(name = "request_hash", length = 64, updatable = false)
	private String requestHash;

	@Column(name = "creado_por", nullable = false, updatable = false)
	private long creadoPor;

	@Column(name = "expira_en", nullable = false, updatable = false)
	private Instant expiraEn;

	@Column(name = "resuelto_en")
	private Instant resueltoEn;

	/** El debito automatico al que pertenece este cobro mensual; nulo en un pago por periodo (V68). */
	@Column(name = "debito_id", updatable = false)
	private Long debitoId;

	@Version
	@Column(name = "version", nullable = false)
	private long version;

	protected IntentoDePago() {
		// Requerido por JPA.
	}

	public IntentoDePago(long organizationId, long subscriptionId, String planCode, Set<Servicio> servicios,
			Set<Adicional> adicionales, int meses, BigDecimal montoMensualUsd, BigDecimal porcentajeDescuento,
			BigDecimal totalUsd, BigDecimal arsPorUsd, BigDecimal total, String idempotencyKey, long creadoPor, Instant ahora) {
		if (total == null || total.signum() <= 0) {
			throw new IllegalArgumentException("El total del pago tiene que ser mayor a cero");
		}
		if (totalUsd == null || totalUsd.signum() <= 0 || arsPorUsd == null || arsPorUsd.signum() <= 0) {
			throw new IllegalArgumentException("El total en dolares y el tipo de cambio tienen que ser mayores a cero");
		}
		this.referencia = UUID.randomUUID();
		this.origen = OrigenDeIntento.CENTRO;
		this.organizationId = organizationId;
		this.subscriptionId = subscriptionId;
		this.planCode = planCode;
		this.kinesiologia = servicios.contains(Servicio.KINESIOLOGIA);
		this.actividades = servicios.contains(Servicio.ACTIVIDADES);
		Adicional.exigirExcluyentes(adicionales);
		this.ia = adicionales.contains(Adicional.IA);
		this.iaPropia = adicionales.contains(Adicional.IA_PROPIA);
		this.meses = meses;
		this.montoMensualUsd = montoMensualUsd;
		this.porcentajeDescuento = porcentajeDescuento;
		this.totalUsd = totalUsd;
		this.arsPorUsd = arsPorUsd;
		this.total = total;
		this.moneda = MONEDA;
		this.estado = EstadoDeIntento.CREADO;
		this.idempotencyKey = idempotencyKey;
		this.creadoPor = creadoPor;
		this.expiraEn = ahora.plus(VIGENCIA);
	}

	/**
	 * Intento de una compra directa desde la landing (tramo B): sin centro todavia, creado por la
	 * cuenta del sistema y con el hash del pedido para la idempotencia.
	 */
	public static IntentoDePago paraCompra(String planCode, Set<Servicio> servicios, Set<Adicional> adicionales,
			int meses, BigDecimal montoMensualUsd, BigDecimal porcentajeDescuento, BigDecimal totalUsd,
			BigDecimal arsPorUsd, BigDecimal total, String idempotencyKey, String requestHash, long cuentaDelSistema,
			Instant ahora) {
		if (requestHash == null || requestHash.isBlank()) {
			throw new IllegalArgumentException("Una compra directa necesita el hash del pedido");
		}
		IntentoDePago intento = new IntentoDePago(0L, 0L, planCode, servicios, adicionales, meses, montoMensualUsd,
				porcentajeDescuento, totalUsd, arsPorUsd, total, idempotencyKey, cuentaDelSistema, ahora);
		intento.origen = OrigenDeIntento.COMPRA;
		intento.organizationId = null;
		intento.subscriptionId = null;
		intento.requestHash = requestHash;
		return intento;
	}

	/**
	 * Un cobro mensual del debito automatico (V68): intento del centro de un mes, sin descuento,
	 * con el monto que cobro Mercado Pago. La clave de idempotencia es el id del cobro autorizado, asi
	 * dos notificaciones del mismo cobro chocan contra el unique (organization_id, idempotency_key).
	 */
	public static IntentoDePago deDebito(DebitoAutomatico debito, String planCode, Set<Servicio> servicios,
			Set<Adicional> adicionales, BigDecimal montoCobrado, String cobroAutorizadoId, Instant ahora) {
		IntentoDePago intento = new IntentoDePago(debito.getOrganizationId(), debito.getSubscriptionId(), planCode,
				servicios, adicionales, 1, debito.getMontoUsd(), BigDecimal.ZERO.setScale(2), debito.getMontoUsd(),
				debito.getArsPorUsd(), montoCobrado, claveDeDebito(cobroAutorizadoId), debito.getCreadoPor(), ahora);
		intento.debitoId = debito.getId();
		return intento;
	}

	/** La clave de idempotencia del intento de un cobro autorizado del debito. */
	public static String claveDeDebito(String cobroAutorizadoId) {
		return "debito:" + cobroAutorizadoId;
	}

	public boolean esDeDebito() {
		return debitoId != null;
	}

	public boolean esCompra() {
		return origen == OrigenDeIntento.COMPRA;
	}

	/** El estado con que se muestra: un CREADO pasado {@code expira_en} esta VENCIDO. */
	public EstadoDeIntento estadoEfectivo(Instant ahora) {
		return estado == EstadoDeIntento.CREADO && !ahora.isBefore(expiraEn) ? EstadoDeIntento.VENCIDO : estado;
	}

	/** Mercado Pago creo la preferencia: el centro ya puede ir a pagar. */
	public void preferenciaCreada(String preferenciaId, String initPoint) {
		this.preferenciaId = preferenciaId;
		this.initPoint = initPoint;
	}

	/** No se pudo crear la preferencia: el intento termina RECHAZADO y se reintenta con otro. */
	public void sinPreferencia(String detalle, Instant ahora) {
		this.estado = EstadoDeIntento.RECHAZADO;
		this.detalleEstadoMp = recortar(detalle);
		this.resueltoEn = ahora;
	}

	/** Mercado Pago aprobo el pago, los montos coinciden y el cobro quedo registrado. */
	public void aprobado(String pagoId, String estadoMp, String detalle, long cobroId, Instant ahora) {
		informado(pagoId, estadoMp, detalle);
		this.estado = EstadoDeIntento.APROBADO;
		this.cobroId = cobroId;
		this.motivoRevision = null;
		this.resueltoEn = ahora;
	}

	/**
	 * Compra directa: Mercado Pago aprobo y los montos coinciden, pero el cobro se registra recien
	 * cuando el centro existe ({@link #acreditado}). Queda APROBADO sin {@code cobro_id}.
	 */
	public void aprobadoSinCobro(String pagoId, String estadoMp, String detalle, Instant ahora) {
		informado(pagoId, estadoMp, detalle);
		this.estado = EstadoDeIntento.APROBADO;
		this.motivoRevision = null;
		this.resueltoEn = ahora;
	}

	/**
	 * Compra directa: el alta creo el centro y el cobro quedo registrado. Fija centro, suscripcion y
	 * cobro de una vez; un intento a revisar que la plataforma reintento vuelve a APROBADO.
	 */
	public void acreditado(long organizationId, long subscriptionId, long cobroId, Instant ahora) {
		if (!esCompra() || this.organizationId != null) {
			throw new IllegalStateException("Solo se acredita una vez un intento de compra directa");
		}
		this.organizationId = organizationId;
		this.subscriptionId = subscriptionId;
		this.cobroId = cobroId;
		this.estado = EstadoDeIntento.APROBADO;
		this.motivoRevision = null;
		this.resueltoEn = ahora;
	}

	/** Compra directa cuyo alta no termino: queda a revisar sin tocar lo que informo Mercado Pago. */
	public void altaARevisar(String motivo, Instant ahora) {
		this.estado = EstadoDeIntento.A_REVISAR;
		this.motivoRevision = recortar(motivo);
		this.resueltoEn = ahora;
	}

	/** Aprobado en Mercado Pago pero sin cobro registrado: lo decide la plataforma (spec §6.3). */
	public void aRevisar(String pagoId, String estadoMp, String detalle, String motivo, Instant ahora) {
		informado(pagoId, estadoMp, detalle);
		this.estado = EstadoDeIntento.A_REVISAR;
		this.motivoRevision = recortar(motivo);
		this.resueltoEn = ahora;
	}

	/** La plataforma registro el cobro de un intento A_REVISAR (spec §6.3). */
	public void cobroRegistradoPorLaPlataforma(long cobroId, Instant ahora) {
		this.estado = EstadoDeIntento.APROBADO;
		this.cobroId = cobroId;
		this.motivoRevision = null;
		this.resueltoEn = ahora;
	}

	/** La plataforma cerro un intento A_REVISAR sin registrar cobro; la nota queda como motivo. */
	public void resueltoSinCobro(String nota, Instant ahora) {
		this.estado = EstadoDeIntento.RECHAZADO;
		this.motivoRevision = recortar(nota);
		this.resueltoEn = ahora;
	}

	/** Mercado Pago todavia no acredito (efectivo, revision): manda Mercado Pago, no vence en AKINE. */
	public void pendiente(String pagoId, String estadoMp, String detalle) {
		informado(pagoId, estadoMp, detalle);
		this.estado = EstadoDeIntento.PENDIENTE;
		this.motivoRevision = null; // una nota de resolucion vieja no se queda pegada a un pago nuevo
	}

	/** Mercado Pago rechazo o cancelo el pago. */
	public void rechazado(String pagoId, String estadoMp, String detalle, Instant ahora) {
		informado(pagoId, estadoMp, detalle);
		this.estado = EstadoDeIntento.RECHAZADO;
		this.motivoRevision = null;
		this.resueltoEn = ahora;
	}

	/** Devuelto o con contracargo despues de aprobado. No toca {@code pagado_hasta} (spec §6.5). */
	public void devuelto(String estadoMp, String detalle, Instant ahora) {
		this.estadoMp = recortar(estadoMp, ESTADO_MP_MAXIMO);
		this.detalleEstadoMp = recortar(detalle);
		this.estado = EstadoDeIntento.DEVUELTO;
		this.resueltoEn = ahora;
	}

	/**
	 * Devolucion o contracargo de un pago A_REVISAR, que no tiene cobro: no cambia el estado, sólo
	 * deja a la vista lo que informo Mercado Pago (y con eso se bloquea registrar el cobro).
	 */
	public void devolucionInformada(String estadoMp, String detalle) {
		this.estadoMp = recortar(estadoMp, ESTADO_MP_MAXIMO);
		this.detalleEstadoMp = recortar(detalle);
	}

	private void informado(String pagoId, String estadoMp, String detalle) {
		this.pagoMpId = pagoId;
		this.estadoMp = recortar(estadoMp, ESTADO_MP_MAXIMO);
		this.detalleEstadoMp = recortar(detalle);
	}

	private static String recortar(String texto) {
		return recortar(texto, DETALLE_MAXIMO);
	}

	private static String recortar(String texto, int maximo) {
		return texto == null || texto.length() <= maximo ? texto : texto.substring(0, maximo);
	}

	public Set<Servicio> getServicios() {
		Set<Servicio> s = EnumSet.noneOf(Servicio.class);
		if (kinesiologia) {
			s.add(Servicio.KINESIOLOGIA);
		}
		if (actividades) {
			s.add(Servicio.ACTIVIDADES);
		}
		return s;
	}

	public Set<Adicional> getAdicionales() {
		return adicionales(ia, iaPropia);
	}

	public Long getId() { return id; }
	public UUID getReferencia() { return referencia; }
	public OrigenDeIntento getOrigen() { return origen; }
	public Long getOrganizationId() { return organizationId; }
	public Long getSubscriptionId() { return subscriptionId; }
	public String getRequestHash() { return requestHash; }
	public String getPlanCode() { return planCode; }
	public int getMeses() { return meses; }
	public BigDecimal getMontoMensualUsd() { return montoMensualUsd; }
	public BigDecimal getTotalUsd() { return totalUsd; }
	public BigDecimal getArsPorUsd() { return arsPorUsd; }
	public BigDecimal getPorcentajeDescuento() { return porcentajeDescuento; }
	public BigDecimal getTotal() { return total; }
	public String getMoneda() { return moneda; }
	public EstadoDeIntento getEstado() { return estado; }
	public String getMotivoRevision() { return motivoRevision; }
	public String getPreferenciaId() { return preferenciaId; }
	public String getInitPoint() { return initPoint; }
	public String getPagoMpId() { return pagoMpId; }
	public String getEstadoMp() { return estadoMp; }
	public String getDetalleEstadoMp() { return detalleEstadoMp; }
	public Long getCobroId() { return cobroId; }
	public String getIdempotencyKey() { return idempotencyKey; }
	public long getCreadoPor() { return creadoPor; }
	public Instant getExpiraEn() { return expiraEn; }
	public Instant getResueltoEn() { return resueltoEn; }
	public Long getDebitoId() { return debitoId; }
	public long getVersion() { return version; }

	private static Set<Adicional> adicionales(boolean integrada, boolean propia) {
		Set<Adicional> adicionales = EnumSet.noneOf(Adicional.class);
		if (integrada) {
			adicionales.add(Adicional.IA);
		}
		if (propia) {
			adicionales.add(Adicional.IA_PROPIA);
		}
		return adicionales;
	}
}
