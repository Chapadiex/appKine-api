package com.akine.billing.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * Factura electronica de un cobro, o su nota de credito (docs/diseno/AKINE-arca-facturas.md).
 *
 * <p>La fila nace {@code PENDIENTE} con un INSERT idempotente (uno por cobro, uno por factura) y se
 * completa al autorizar. Un comprobante autorizado no cambia nunca: la factura de un cobro anulado
 * se cancela con su nota de credito, no se edita ni se borra.
 */
@Entity
@Table(name = "comprobante_fiscal")
public class ComprobanteFiscal {

	@Id
	private Long id;

	@Column(name = "organization_id", nullable = false, updatable = false)
	private Long organizationId;

	@Column(name = "consultorio_id", nullable = false, updatable = false)
	private Long consultorioId;

	@Column(name = "cobro_id", nullable = false, updatable = false)
	private Long cobroId;

	@Enumerated(EnumType.STRING)
	@Column(name = "clase", nullable = false, updatable = false, length = 16)
	private ClaseComprobanteFiscal clase;

	@Column(name = "comprobante_asociado_id", updatable = false)
	private Long comprobanteAsociadoId;

	@Enumerated(EnumType.STRING)
	@Column(name = "estado", nullable = false, length = 16)
	private EstadoComprobanteFiscal estado;

	@Column(name = "ambiente", length = 16)
	private String ambiente;

	@Column(name = "cuit_emisor", length = 11)
	private String cuitEmisor;

	@Column(name = "punto_venta")
	private Integer puntoVenta;

	@Column(name = "tipo_comprobante")
	private Integer tipoComprobante;

	@Column(name = "numero")
	private Long numero;

	@Column(name = "fecha")
	private LocalDate fecha;

	@Column(name = "importe", nullable = false, precision = 12, scale = 2, updatable = false)
	private BigDecimal importe;

	@Column(name = "moneda", nullable = false, length = 3, updatable = false)
	private String moneda;

	@Column(name = "receptor_doc_tipo")
	private Integer receptorDocTipo;

	@Column(name = "receptor_doc_nro")
	private Long receptorDocNro;

	@Column(name = "receptor_nombre", length = 200)
	private String receptorNombre;

	@Column(name = "cae", length = 14)
	private String cae;

	@Column(name = "cae_vence")
	private LocalDate caeVence;

	@Column(name = "detalle_rechazo", length = 500)
	private String detalleRechazo;

	@Column(name = "intentos", nullable = false)
	private int intentos;

	@Column(name = "creado_por_cuenta_id", updatable = false)
	private Long creadoPorCuentaId;

	@Version
	@Column(name = "version", nullable = false)
	private long version;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected ComprobanteFiscal() {
		// Requerido por JPA. Las filas nacen por ComprobanteFiscalRepositoryPort#asegurar*.
	}

	@PrePersist
	@PreUpdate
	void sellar() {
		updatedAt = Instant.now();
		if (createdAt == null) {
			createdAt = updatedAt;
		}
	}

	public boolean autorizado() {
		return estado == EstadoComprobanteFiscal.AUTORIZADO;
	}

	/** Quien recibe: DNI del paciente (96) o consumidor final sin identificar (99, numero 0). */
	public void fijarReceptor(int docTipo, long docNro, String nombre) {
		exigirSinAutorizar();
		this.receptorDocTipo = docTipo;
		this.receptorDocNro = docNro;
		this.receptorNombre = nombre == null || nombre.length() <= 200 ? nombre : nombre.substring(0, 200);
	}

	@SuppressWarnings("checkstyle:ParameterNumber")
	public void autorizar(String ambiente, String cuitEmisor, int puntoVenta, int tipoComprobante, long numero,
			LocalDate fecha, String cae, LocalDate caeVence) {
		exigirSinAutorizar();
		this.estado = EstadoComprobanteFiscal.AUTORIZADO;
		this.ambiente = ambiente;
		this.cuitEmisor = cuitEmisor;
		this.puntoVenta = puntoVenta;
		this.tipoComprobante = tipoComprobante;
		this.numero = numero;
		this.fecha = fecha;
		this.cae = cae;
		this.caeVence = caeVence;
		this.detalleRechazo = null;
		this.intentos++;
	}

	public void rechazar(String detalle) {
		exigirSinAutorizar();
		this.estado = EstadoComprobanteFiscal.RECHAZADO;
		this.detalleRechazo = detalle == null || detalle.length() <= 500 ? detalle : detalle.substring(0, 500);
		this.intentos++;
	}

	/** El cobro se anulo antes de que ARCA autorizara la factura: no se va a pedir. */
	public void cancelar() {
		exigirSinAutorizar();
		this.estado = EstadoComprobanteFiscal.CANCELADO;
	}

	private void exigirSinAutorizar() {
		if (autorizado()) {
			throw new IllegalStateException("El comprobante " + id + " ya esta autorizado: no cambia");
		}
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

	public Long getCobroId() {
		return cobroId;
	}

	public ClaseComprobanteFiscal getClase() {
		return clase;
	}

	public Long getComprobanteAsociadoId() {
		return comprobanteAsociadoId;
	}

	public EstadoComprobanteFiscal getEstado() {
		return estado;
	}

	public String getAmbiente() {
		return ambiente;
	}

	public String getCuitEmisor() {
		return cuitEmisor;
	}

	public Integer getPuntoVenta() {
		return puntoVenta;
	}

	public Integer getTipoComprobante() {
		return tipoComprobante;
	}

	public Long getNumero() {
		return numero;
	}

	public LocalDate getFecha() {
		return fecha;
	}

	public BigDecimal getImporte() {
		return importe;
	}

	public String getMoneda() {
		return moneda;
	}

	public Integer getReceptorDocTipo() {
		return receptorDocTipo;
	}

	public Long getReceptorDocNro() {
		return receptorDocNro;
	}

	public String getReceptorNombre() {
		return receptorNombre;
	}

	public String getCae() {
		return cae;
	}

	public LocalDate getCaeVence() {
		return caeVence;
	}

	public String getDetalleRechazo() {
		return detalleRechazo;
	}

	public int getIntentos() {
		return intentos;
	}

	public long getVersion() {
		return version;
	}

	public Instant getCreatedAt() {
		return createdAt;
	}
}
