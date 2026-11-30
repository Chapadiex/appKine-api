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

/**
 * Compra directa de un centro desde la landing (28/11/2026, V62, tramo B §3.2).
 *
 * <p>1-1 con su {@link IntentoDePago} ({@code origen = COMPRA}), que congela plan, servicios, IA,
 * meses y cotizacion. Aca viven los datos del comprador y del centro a crear, y el avance del alta.
 * Global hasta que el centro existe. Nunca se borra.
 */
@Entity
@Table(name = "compra_directa")
public class CompraDirecta extends TimestampedEntity {

	private static final int MOTIVO_MAXIMO = 200;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "intento_id", nullable = false, updatable = false)
	private long intentoId;

	@Column(name = "nombre", nullable = false, length = 80, updatable = false)
	private String nombre;

	@Column(name = "apellido", nullable = false, length = 80, updatable = false)
	private String apellido;

	@Column(name = "email", nullable = false, length = 254, updatable = false)
	private String email;

	@Column(name = "telefono", length = 40, updatable = false)
	private String telefono;

	@Column(name = "nombre_centro", nullable = false, length = 120, updatable = false)
	private String nombreCentro;

	@Column(name = "ciudad", length = 120, updatable = false)
	private String ciudad;

	@Column(name = "zona_horaria", nullable = false, length = 64, updatable = false)
	private String zonaHoraria;

	@Column(name = "terminos_version", length = 40, updatable = false)
	private String terminosVersion;

	@Enumerated(EnumType.STRING)
	@Column(name = "estado", nullable = false, length = 16)
	private EstadoDeCompra estado;

	@Column(name = "organization_id")
	private Long organizationId;

	@Column(name = "motivo", length = 200)
	private String motivo;

	@Enumerated(EnumType.STRING)
	@Column(name = "causa_revision", length = 20)
	private CausaDeRevision causaRevision;

	@Version
	@Column(name = "version", nullable = false)
	private long version;

	protected CompraDirecta() {
		// Requerido por JPA.
	}

	public CompraDirecta(long intentoId, String nombre, String apellido, String email, String telefono,
			String nombreCentro, String ciudad, String zonaHoraria, String terminosVersion) {
		this.intentoId = intentoId;
		this.nombre = nombre;
		this.apellido = apellido;
		this.email = email;
		this.telefono = telefono;
		this.nombreCentro = nombreCentro;
		this.ciudad = ciudad;
		this.zonaHoraria = zonaHoraria;
		this.terminosVersion = terminosVersion;
		this.estado = EstadoDeCompra.ESPERANDO_PAGO;
	}

	/** El pago se aprobo: corre el alta. Solo desde ESPERANDO_PAGO. */
	public void provisionando() {
		if (estado == EstadoDeCompra.ESPERANDO_PAGO) {
			this.estado = EstadoDeCompra.PROVISIONANDO;
			this.motivo = null;
		}
	}

	/** Centro creado, duenio invitado y cobro acreditado. */
	public void lista(long organizationId) {
		this.organizationId = organizationId;
		this.estado = EstadoDeCompra.LISTA;
		this.motivo = null;
		this.causaRevision = null;
	}

	/**
	 * El alta no termino o el pago no lo permite: lo decide la plataforma. Nunca pisa LISTA ni
	 * CERRADA. La causa decide si se puede reintentar el alta ({@link #admiteReintento}).
	 */
	public void aRevisar(CausaDeRevision causa, String motivo) {
		if (estado == EstadoDeCompra.LISTA || estado == EstadoDeCompra.CERRADA) {
			return;
		}
		this.estado = EstadoDeCompra.A_REVISAR;
		this.causaRevision = causa;
		this.motivo = recortar(motivo);
	}

	/**
	 * Llego otro pago aprobado cuando la compra ya no esperaba pago. Una compra cerrada sigue
	 * cerrada y conserva la nota de la plataforma (el motivo nuevo queda en el intento); una abierta
	 * pasa a revisar. En los dos casos la causa queda {@link CausaDeRevision#SEGUNDO_PAGO}.
	 */
	public void segundoPago(String motivo) {
		if (estado == EstadoDeCompra.LISTA) {
			return;
		}
		this.causaRevision = CausaDeRevision.SEGUNDO_PAGO;
		if (estado != EstadoDeCompra.CERRADA) {
			this.estado = EstadoDeCompra.A_REVISAR;
			this.motivo = recortar(motivo);
		}
	}

	/** La plataforma la resolvio sin cobro (devolucion en Mercado Pago). Conserva la causa. */
	public void cerrada(String nota) {
		this.estado = EstadoDeCompra.CERRADA;
		this.motivo = recortar(nota);
	}

	/** Mercado Pago devolvio el pago antes de crear el centro: se cierra sola (tramo B §9.3). */
	public void devueltaAntesDelAlta(String nota) {
		if (estado == EstadoDeCompra.LISTA) {
			return;
		}
		this.estado = EstadoDeCompra.CERRADA;
		this.causaRevision = CausaDeRevision.DEVUELTO;
		this.motivo = recortar(nota);
	}

	/**
	 * Si la plataforma puede reintentar el alta: trabada en PROVISIONANDO, o a revisar porque el alta
	 * fallo. Nunca con otro monto, un segundo pago o una devolucion: crearia un centro por un pago que
	 * no corresponde, o registraria un total que no se cobro.
	 */
	public boolean admiteReintento() {
		return estado == EstadoDeCompra.PROVISIONANDO
				|| (estado == EstadoDeCompra.A_REVISAR && causaRevision == CausaDeRevision.ALTA_FALLIDA);
	}

	private static String recortar(String texto) {
		return texto == null || texto.length() <= MOTIVO_MAXIMO ? texto : texto.substring(0, MOTIVO_MAXIMO);
	}

	/** {@code e•••@dominio}: lo unico del comprador que ve la consulta publica. */
	public String emailEnmascarado() {
		int arroba = email.indexOf('@');
		if (arroba <= 0) {
			return "•••";
		}
		return email.charAt(0) + "•••" + email.substring(arroba);
	}

	public Long getId() { return id; }
	public long getIntentoId() { return intentoId; }
	public String getNombre() { return nombre; }
	public String getApellido() { return apellido; }
	public String getEmail() { return email; }
	public String getTelefono() { return telefono; }
	public String getNombreCentro() { return nombreCentro; }
	public String getCiudad() { return ciudad; }
	public String getZonaHoraria() { return zonaHoraria; }
	public String getTerminosVersion() { return terminosVersion; }
	public EstadoDeCompra getEstado() { return estado; }
	public Long getOrganizationId() { return organizationId; }
	public String getMotivo() { return motivo; }
	public CausaDeRevision getCausaRevision() { return causaRevision; }
	public long getVersion() { return version; }
}
