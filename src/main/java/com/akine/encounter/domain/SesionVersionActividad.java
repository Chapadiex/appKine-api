package com.akine.encounter.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Foto inmutable del valor de una actividad en una version de la sesion (V96), como
 * {@link SesionVersionMedicion}. Lleva el nombre de la actividad de ese momento: renombrarla
 * despues no cambia lo que dice la version.
 */
@Entity
@Table(name = "sesion_version_actividad")
public class SesionVersionActividad {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "organization_id", nullable = false, updatable = false)
	private Long organizationId;

	@Column(name = "actividad_id", nullable = false, updatable = false)
	private Long actividadId;

	@Column(name = "actividad_nombre", nullable = false, length = 80, updatable = false)
	private String actividadNombre;

	@Column(name = "valor", nullable = false, updatable = false)
	private int valor;

	@Column(name = "registrada_en", nullable = false, updatable = false)
	private Instant registradaEn;

	@Column(name = "registrada_por_cuenta_id", nullable = false, updatable = false)
	private Long registradaPorCuentaId;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	protected SesionVersionActividad() {
		// Requerido por JPA.
	}

	SesionVersionActividad(FotoClinica.Actividad viva, Instant createdAt) {
		this.organizationId = viva.valor().getOrganizationId();
		this.actividadId = viva.valor().getActividadId();
		this.actividadNombre = viva.nombre();
		this.valor = viva.valor().getValor();
		this.registradaEn = viva.valor().getRegistradaEn();
		this.registradaPorCuentaId = viva.valor().getRegistradaPorCuentaId();
		this.createdAt = createdAt;
	}

	public Long getActividadId() {
		return actividadId;
	}

	public String getActividadNombre() {
		return actividadNombre;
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
