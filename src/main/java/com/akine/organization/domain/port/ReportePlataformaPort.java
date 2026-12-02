package com.akine.organization.domain.port;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Datos crudos del reporte de plataforma (01/12/2026). SQL plano y sin agregar: el servicio filtra
 * y agrupa en memoria, que a la escala de la plataforma (cientos de centros) es lo simple.
 */
public interface ReportePlataformaPort {

	record Centro(long id, Instant creadoEn, String estado, String planCode, Instant pruebaHasta,
			Instant pagadoHasta) {
	}

	record Cobro(long organizationId, Instant registradoEn, String origen, BigDecimal totalArs,
			BigDecimal totalUsd, Instant periodoDesde, Instant periodoHasta) {
	}

	record Transicion(long organizationId, String desde, String hacia, Instant cuando) {
	}

	record PedidoDePrueba(String estado, Instant recibidoEn) {
	}

	record CambioDePlan(long organizationId, String planAnterior, String planNuevo, String estado,
			Instant pedidoEn) {
	}

	record Cargo(long organizationId, String estado, BigDecimal importe, Instant creadoEn) {
	}

	List<Centro> centros();

	/** Cobros vigentes (sin anular). */
	List<Cobro> cobros();

	List<Transicion> transiciones();

	List<PedidoDePrueba> pedidosDePrueba();

	List<CambioDePlan> cambiosDePlan();

	List<Cargo> cargos();
}
