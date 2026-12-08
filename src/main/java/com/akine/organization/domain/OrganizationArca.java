package com.akine.organization.domain;

import java.time.Instant;

import com.akine.organization.spi.AmbienteArca;
import com.akine.organization.spi.CondicionIva;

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
 * Datos del centro para autorizar comprobantes en ARCA (docs/diseno/AKINE-arca.md). La fila nace en
 * la primera edicion. Clave privada y ticket viajan ya cifrados: esta entidad nunca ve un secreto en
 * claro.
 */
@Entity
@Table(name = "organization_arca")
public class OrganizationArca extends TimestampedEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "organization_id", nullable = false, updatable = false)
	private Long organizationId;

	@Enumerated(EnumType.STRING)
	@Column(name = "ambiente", nullable = false, length = 16)
	private AmbienteArca ambiente = AmbienteArca.SIMULADO;

	@Column(name = "cuit", length = 11)
	private String cuit;

	@Enumerated(EnumType.STRING)
	@Column(name = "condicion_iva", length = 24)
	private CondicionIva condicionIva;

	@Column(name = "punto_venta")
	private Integer puntoVenta;

	@Column(name = "certificado_pem")
	private String certificadoPem;

	@Column(name = "certificado_sujeto", length = 300)
	private String certificadoSujeto;

	@Column(name = "certificado_vence")
	private Instant certificadoVence;

	@Column(name = "clave_privada_cifrada")
	private String clavePrivadaCifrada;

	@Column(name = "ticket_cifrado")
	private String ticketCifrado;

	@Column(name = "ticket_vence")
	private Instant ticketVence;

	@Column(name = "ultima_prueba_en")
	private Instant ultimaPruebaEn;

	@Column(name = "ultima_prueba_ok")
	private Boolean ultimaPruebaOk;

	@Column(name = "ultima_prueba_detalle", length = 500)
	private String ultimaPruebaDetalle;

	@Column(name = "facturar_cobros_automaticamente", nullable = false)
	private boolean facturarCobrosAutomaticamente;

	@Version
	@Column(name = "version", nullable = false)
	private long version;

	protected OrganizationArca() {
	}

	/**
	 * Cambia los datos fiscales. Otro CUIT u otro ambiente invalidan el ticket (es de otro
	 * contribuyente o de otro WSAA) y la ultima prueba (probaba otra cosa).
	 */
	public void cambiarDatos(String cuit, CondicionIva condicionIva, int puntoVenta, AmbienteArca ambiente) {
		boolean otroDestino = !cuit.equals(this.cuit) || ambiente != this.ambiente;
		this.cuit = cuit;
		this.condicionIva = condicionIva;
		this.puntoVenta = puntoVenta;
		this.ambiente = ambiente;
		if (otroDestino) {
			olvidarTicket();
			olvidarPrueba();
		}
	}

	/** Clave nueva sin certificado todavia: el centro va a pedirlo a ARCA con el CSR. */
	public void reemplazarClave(String clavePrivadaCifrada) {
		this.clavePrivadaCifrada = clavePrivadaCifrada;
		this.certificadoPem = null;
		this.certificadoSujeto = null;
		this.certificadoVence = null;
		olvidarTicket();
		olvidarPrueba();
	}

	public void cargarCertificado(String certificadoPem, String sujeto, Instant vence, String clavePrivadaCifrada) {
		this.certificadoPem = certificadoPem;
		this.certificadoSujeto = sujeto;
		this.certificadoVence = vence;
		this.clavePrivadaCifrada = clavePrivadaCifrada;
		olvidarTicket();
		olvidarPrueba();
	}

	public void cambiarFacturacionAutomatica(boolean facturarCobrosAutomaticamente) {
		this.facturarCobrosAutomaticamente = facturarCobrosAutomaticamente;
	}

	public void guardarTicket(String ticketCifrado, Instant vence) {
		this.ticketCifrado = ticketCifrado;
		this.ticketVence = vence;
	}

	public void registrarPrueba(Instant en, boolean ok, String detalle) {
		this.ultimaPruebaEn = en;
		this.ultimaPruebaOk = ok;
		this.ultimaPruebaDetalle = detalle == null || detalle.length() <= 500 ? detalle : detalle.substring(0, 500);
	}

	public boolean ticketVigente(Instant ahora) {
		return ticketCifrado != null && ticketVence != null && ticketVence.isAfter(ahora.plusSeconds(60));
	}

	public boolean datosCompletos() {
		return cuit != null && condicionIva != null && puntoVenta != null;
	}

	private void olvidarTicket() {
		this.ticketCifrado = null;
		this.ticketVence = null;
	}

	private void olvidarPrueba() {
		this.ultimaPruebaEn = null;
		this.ultimaPruebaOk = null;
		this.ultimaPruebaDetalle = null;
	}

	public Long getOrganizationId() {
		return organizationId;
	}

	public AmbienteArca getAmbiente() {
		return ambiente;
	}

	public String getCuit() {
		return cuit;
	}

	public CondicionIva getCondicionIva() {
		return condicionIva;
	}

	public Integer getPuntoVenta() {
		return puntoVenta;
	}

	public String getCertificadoPem() {
		return certificadoPem;
	}

	public String getCertificadoSujeto() {
		return certificadoSujeto;
	}

	public Instant getCertificadoVence() {
		return certificadoVence;
	}

	public String getClavePrivadaCifrada() {
		return clavePrivadaCifrada;
	}

	public String getTicketCifrado() {
		return ticketCifrado;
	}

	public Instant getTicketVence() {
		return ticketVence;
	}

	public Instant getUltimaPruebaEn() {
		return ultimaPruebaEn;
	}

	public Boolean getUltimaPruebaOk() {
		return ultimaPruebaOk;
	}

	public String getUltimaPruebaDetalle() {
		return ultimaPruebaDetalle;
	}

	public boolean isFacturarCobrosAutomaticamente() {
		return facturarCobrosAutomaticamente;
	}

	public long getVersion() {
		return version;
	}
}
