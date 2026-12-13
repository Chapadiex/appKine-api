package com.akine.clinical.domain;

import com.akine.clinical.spi.LadoDeLaMedida;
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
import java.time.Instant;
import java.time.LocalDate;

/**
 * El valor al que se quiere llevar una medida del catalogo en un caso, de un lado (V95).
 *
 * <p>Una viva por (caso, medida, lado): lo garantiza un unique parcial en la base y lo chequea
 * antes el servicio, con el caso bloqueado. Cambiar el valor es editarla; sacarla es baja
 * logica, y la meta vieja queda para la historia.
 *
 * <p>El rango de la medida lo valida el servicio, que conoce la definicion (es de
 * {@code resource}); aca se validan las invariantes propias.
 */
@Entity
@Table(name = "caso_meta")
public class MetaDelCaso extends MarcaTemporal {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "organization_id", nullable = false, updatable = false)
	private Long organizationId;

	@Column(name = "caso_id", nullable = false, updatable = false)
	private Long casoId;

	@Column(name = "definicion_id", nullable = false, updatable = false)
	private Long definicionId;

	@Enumerated(EnumType.STRING)
	@Column(name = "lateralidad", nullable = false, updatable = false, length = 16)
	private LadoDeLaMedida lateralidad;

	@Column(name = "valor", nullable = false, precision = 10, scale = 3)
	private BigDecimal valor;

	@Column(name = "fecha_objetivo")
	private LocalDate fechaObjetivo;

	@Column(name = "creada_por", nullable = false, updatable = false)
	private Long creadaPor;

	@Column(name = "deleted_at")
	private Instant deletedAt;

	@Version
	@Column(name = "version", nullable = false)
	private long version;

	protected MetaDelCaso() {
		// Requerido por JPA.
	}

	@SuppressWarnings("checkstyle:ParameterNumber")
	public MetaDelCaso(
			Long organizationId,
			Long casoId,
			Long definicionId,
			LadoDeLaMedida lateralidad,
			BigDecimal valor,
			LocalDate fechaObjetivo,
			Long creadaPor) {

		this.organizationId = exigir(organizationId, "La meta pertenece a una organizacion");
		this.casoId = exigir(casoId, "La meta es siempre de un caso");
		this.definicionId = exigir(definicionId, "La meta es siempre de una medida");
		this.lateralidad = lateralidad == null ? LadoDeLaMedida.NO_APLICA : lateralidad;
		this.valor = exigir(valor, "La meta exige un valor");
		this.fechaObjetivo = fechaObjetivo;
		this.creadaPor = exigir(creadaPor, "La meta registra siempre a quien la cargo");
	}

	/** Cambia el valor buscado y la fecha objetivo. La medida y el lado no cambian: es otra meta. */
	public void cambiar(BigDecimal nuevoValor, LocalDate nuevaFecha) {
		exigirViva();
		this.valor = exigir(nuevoValor, "La meta exige un valor");
		this.fechaObjetivo = nuevaFecha;
	}

	/** Baja logica. Sacar dos veces la misma meta no es un error: es el mismo pedido. */
	public void sacar(Instant ahora) {
		if (deletedAt == null) {
			this.deletedAt = exigir(ahora, "La baja registra su instante");
		}
	}

	public boolean estaViva() {
		return deletedAt == null;
	}

	private void exigirViva() {
		if (!estaViva()) {
			throw new IllegalStateException("La meta " + id + " ya no esta vigente");
		}
	}

	private static <T> T exigir(T valor, String mensaje) {
		if (valor == null) {
			throw new IllegalArgumentException(mensaje);
		}
		return valor;
	}

	public Long getId() {
		return id;
	}

	public Long getOrganizationId() {
		return organizationId;
	}

	public Long getCasoId() {
		return casoId;
	}

	public Long getDefinicionId() {
		return definicionId;
	}

	public LadoDeLaMedida getLateralidad() {
		return lateralidad;
	}

	public BigDecimal getValor() {
		return valor;
	}

	public LocalDate getFechaObjetivo() {
		return fechaObjetivo;
	}

	public Long getCreadaPor() {
		return creadaPor;
	}

	public Instant getDeletedAt() {
		return deletedAt;
	}

	public long getVersion() {
		return version;
	}
}
