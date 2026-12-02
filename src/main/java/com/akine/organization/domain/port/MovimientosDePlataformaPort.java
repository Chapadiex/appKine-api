package com.akine.organization.domain.port;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Registro unico de lo cobrado a los centros (01/12/2026): cobros de la suscripcion (manuales y de
 * Mercado Pago) y cargos de ajuste, de todos los centros, del mas nuevo al mas viejo.
 */
public interface MovimientosDePlataformaPort {

	/** Cada filtro en {@code null} no filtra. Las fechas son dias de Cordoba, inclusive. */
	record Filtro(String q, String tipo, String origen, String estado, LocalDate desde, LocalDate hasta) {
	}

	/** Un cobro (tipo COBRO) o un cargo de ajuste (tipo CARGO). */
	record Movimiento(String tipo, long id, long organizationId, String centro, Instant fecha, String origen,
			Integer meses, Instant periodoDesde, Instant periodoHasta, BigDecimal importeArs, BigDecimal importeUsd,
			BigDecimal descuentoPorcentaje, String estado, String detalle, String nota) {
	}

	record Totales(BigDecimal cobradoUsd, BigDecimal cobradoArs, BigDecimal pendienteUsd) {
	}

	List<Movimiento> buscar(Filtro filtro, int pagina, int tamano);

	long contar(Filtro filtro);

	Totales totales(Filtro filtro);
}
