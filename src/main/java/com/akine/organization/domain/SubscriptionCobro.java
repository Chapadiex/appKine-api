package com.akine.organization.domain;

import com.akine.organization.domain.exception.CobroNoAnulableException;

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
import java.time.ZoneId;

/**
 * Un cobro de la suscripcion registrado por la plataforma (19/11/2026,
 * docs/diseno/AKINE-cobro-mensual.md).
 *
 * <p><b>Append-only</b>, como {@link SubscriptionTransition}: sin setters y con un repositorio que
 * solo agrega. La verdad vigente es {@code subscription.pagado_hasta}; estas filas cuentan como se
 * llego a ella.
 */
@Entity
@Table(name = "subscription_cobro")
public class SubscriptionCobro {

	/** Cuantos meses se pueden cobrar de una vez. */
	public static final int MESES_MAXIMOS = 12;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "organization_id", nullable = false, updatable = false)
	private Long organizationId;

	@Column(name = "subscription_id", nullable = false, updatable = false)
	private Long subscriptionId;

	@Column(name = "periodo_desde", nullable = false, updatable = false)
	private Instant periodoDesde;

	@Column(name = "periodo_hasta", nullable = false, updatable = false)
	private Instant periodoHasta;

	@Column(name = "meses", nullable = false, updatable = false)
	private int meses;

	@Column(name = "nota", length = 200, updatable = false)
	private String nota;

	/** Cuenta de plataforma que lo registro. Referencia logica, sin FK fisica. */
	@Column(name = "registrado_por", nullable = false, updatable = false)
	private Long registradoPor;

	@Column(name = "registrado_en", nullable = false, updatable = false)
	private Instant registradoEn;

	@Enumerated(EnumType.STRING)
	@Column(name = "origen", nullable = false, updatable = false, length = 20)
	private OrigenDeCobro origen = OrigenDeCobro.MANUAL;

	/** Importe cobrado; solo en los cobros por Mercado Pago. */
	@Column(name = "total", precision = 12, scale = 2, updatable = false)
	private BigDecimal total;

	/** El mismo importe en dolares, como se cotizo (28/11/2026); solo en los cobros por Mercado Pago. */
	@Column(name = "total_usd", precision = 12, scale = 2, updatable = false)
	private BigDecimal totalUsd;

	/** Intento de pago que lo origino; referencia logica (la FK la agrega el modulo de pagos). */
	@Column(name = "intento_id", updatable = false)
	private Long intentoId;

	/** Descuento que aplico la plataforma en un cobro manual, en porcentaje (01/12/2026, V70). */
	@Column(name = "descuento_porcentaje", precision = 5, scale = 2, updatable = false)
	private BigDecimal descuentoPorcentaje;

	/** Anulacion (01/12/2026, V69): el cobro queda en el historial y deja de contar. */
	@Column(name = "anulado_en")
	private Instant anuladoEn;

	@Column(name = "anulado_por")
	private Long anuladoPor;

	@Column(name = "motivo_anulacion", length = 200)
	private String motivoAnulacion;

	protected SubscriptionCobro() {
		// Requerido por JPA.
	}

	public SubscriptionCobro(Long organizationId, Long subscriptionId, Periodo periodo, int meses, String nota,
			Long registradoPor, Instant registradoEn) {
		this(organizationId, subscriptionId, periodo, meses, nota, registradoPor, registradoEn,
				OrigenDeCobro.MANUAL, null, null, null);
	}

	public SubscriptionCobro(Long organizationId, Long subscriptionId, Periodo periodo, int meses, String nota,
			Long registradoPor, Instant registradoEn, OrigenDeCobro origen, BigDecimal total, BigDecimal totalUsd,
			Long intentoId) {
		this.origen = origen;
		this.total = total;
		this.totalUsd = totalUsd;
		this.intentoId = intentoId;
		this.organizationId = organizationId;
		this.subscriptionId = subscriptionId;
		this.periodoDesde = periodo.desde();
		this.periodoHasta = periodo.hasta();
		this.meses = meses;
		this.nota = nota;
		this.registradoPor = registradoPor;
		this.registradoEn = registradoEn;
	}

	/**
	 * El periodo que cubre un cobro de {@code meses} meses registrado {@code ahora}.
	 *
	 * <p>Empieza en {@code max(pagadoHasta, pruebaHasta, ahora)} ignorando nulos: pagar antes de
	 * vencer conserva el ciclo, pagar en plena prueba conserva los dias que quedan y pagar tarde (o
	 * el primer cobro sin prueba) lo reinicia desde hoy. {@code pruebaHasta} se pasa solo si la
	 * suscripcion sigue en PRUEBA. Termina
	 * {@code meses} meses calendario despues <b>en la zona del centro</b>, para que el 31/01 a las
	 * 21 de Cordoba no caiga en otro dia por estar en UTC; un mes que no tiene ese dia cae en el
	 * ultimo (31/01 + 1 mes = 28/02 o 29/02).
	 */
	public static Periodo periodo(Instant pagadoHasta, Instant pruebaHasta, Instant ahora, int meses, ZoneId zona) {
		if (meses < 1 || meses > MESES_MAXIMOS) {
			throw new IllegalArgumentException("Se cobran de 1 a " + MESES_MAXIMOS + " meses");
		}
		Instant desde = ahora;
		if (pagadoHasta != null && pagadoHasta.isAfter(desde)) {
			desde = pagadoHasta;
		}
		if (pruebaHasta != null && pruebaHasta.isAfter(desde)) {
			desde = pruebaHasta;
		}
		return new Periodo(desde, desde.atZone(zona).plusMonths(meses).toInstant());
	}

	/** Un periodo pagado, {@code [desde, hasta)}. */
	public record Periodo(Instant desde, Instant hasta) {
	}

	public Long getId() {
		return id;
	}

	public Long getOrganizationId() {
		return organizationId;
	}

	public Long getSubscriptionId() {
		return subscriptionId;
	}

	public Instant getPeriodoDesde() {
		return periodoDesde;
	}

	public Instant getPeriodoHasta() {
		return periodoHasta;
	}

	public int getMeses() {
		return meses;
	}

	public String getNota() {
		return nota;
	}

	public Long getRegistradoPor() {
		return registradoPor;
	}

	public OrigenDeCobro getOrigen() {
		return origen;
	}

	public BigDecimal getTotal() {
		return total;
	}

	public BigDecimal getTotalUsd() {
		return totalUsd;
	}

	public BigDecimal getDescuentoPorcentaje() {
		return descuentoPorcentaje;
	}

	/** Antes de guardar: el descuento del cobro manual. */
	public void fijarDescuento(BigDecimal porcentaje) {
		this.descuentoPorcentaje = porcentaje;
	}

	public Instant getAnuladoEn() {
		return anuladoEn;
	}

	public String getMotivoAnulacion() {
		return motivoAnulacion;
	}

	public boolean isAnulado() {
		return anuladoEn != null;
	}

	/** Lo anula; el periodo pagado lo vuelve atras el servicio, que tiene la suscripcion bloqueada. */
	public void anular(String motivo, Long actorAccountId, Instant ahora) {
		if (anuladoEn != null) {
			throw new CobroNoAnulableException("El cobro ya está anulado");
		}
		this.anuladoEn = ahora;
		this.anuladoPor = actorAccountId;
		this.motivoAnulacion = motivo;
	}

	public Long getIntentoId() {
		return intentoId;
	}

	public Instant getRegistradoEn() {
		return registradoEn;
	}
}
