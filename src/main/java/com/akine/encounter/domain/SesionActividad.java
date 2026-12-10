package com.akine.encounter.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Cuanto puede hacer el paciente una actividad de su caso en una sesion, de 0 (no puede) a 10
 * (como antes) (D4, V96).
 *
 * <p>La actividad es de {@code clinical} ({@code caso_actividad}); el valor es de la atencion y
 * vive aca, como las mediciones. Uno por (sesion, actividad). Se escribe mientras la sesion esta
 * en BORRADOR y, despues, solo por enmienda, que deja la foto en {@link SesionVersionActividad}.
 */
@Entity
@Table(name = "sesion_actividad")
public class SesionActividad {

	public static final int MINIMO = 0;

	public static final int MAXIMO = 10;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "organization_id", nullable = false, updatable = false)
	private Long organizationId;

	@Column(name = "sesion_id", nullable = false, updatable = false)
	private Long sesionId;

	@Column(name = "actividad_id", nullable = false, updatable = false)
	private Long actividadId;

	@Column(name = "valor", nullable = false)
	private int valor;

	@Column(name = "registrada_en", nullable = false)
	private Instant registradaEn;

	@Column(name = "registrada_por_cuenta_id", nullable = false)
	private Long registradaPorCuentaId;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected SesionActividad() {
		// Requerido por JPA.
	}

	public SesionActividad(
			Long organizationId, Long sesionId, Long actividadId, int valor, Instant ahora,
			Long cuentaId) {
		this.organizationId = exigir(organizationId, "El valor pertenece a una organizacion");
		this.sesionId = exigir(sesionId, "El valor es siempre de una sesion");
		this.actividadId = exigir(actividadId, "El valor es siempre de una actividad");
		this.valor = exigirEnRango(valor);
		this.registradaEn = exigir(ahora, "El valor registra su instante");
		this.registradaPorCuentaId = exigir(cuentaId, "El valor registra a quien lo cargo");
	}

	/** Cambia el valor. Devuelve {@code false} si era el mismo y no hizo falta tocar nada. */
	public boolean actualizar(int nuevoValor, Instant ahora, Long cuentaId) {
		int limpio = exigirEnRango(nuevoValor);
		if (limpio == valor) {
			return false;
		}
		this.valor = limpio;
		this.registradaEn = exigir(ahora, "El valor registra su instante");
		this.registradaPorCuentaId = exigir(cuentaId, "El valor registra a quien lo cargo");
		return true;
	}

	/** El rango de 0 a 10, que tambien garantiza el CHECK de la base. */
	public static int exigirEnRango(int valor) {
		if (valor < MINIMO || valor > MAXIMO) {
			throw new IllegalArgumentException(
					"El valor de la actividad va de " + MINIMO + " a " + MAXIMO);
		}
		return valor;
	}

	@PrePersist
	void alInsertar() {
		Instant ahora = Instant.now();
		createdAt = ahora;
		updatedAt = ahora;
	}

	@PreUpdate
	void alActualizar() {
		updatedAt = Instant.now();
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

	public Long getSesionId() {
		return sesionId;
	}

	public Long getActividadId() {
		return actividadId;
	}

	public int getValor() {
		return valor;
	}

	public Instant getRegistradaEn() {
		return registradaEn;
	}

	public Long getRegistradaPorCuentaId() {
		return registradaPorCuentaId;
	}
}
