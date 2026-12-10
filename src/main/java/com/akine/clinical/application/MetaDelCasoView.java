package com.akine.clinical.application;

import com.akine.clinical.domain.MetaDelCaso;
import com.akine.clinical.spi.LadoDeLaMedida;
import com.akine.resource.spi.MedicionDefinicionSnapshot;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** Una meta del caso con el nombre y la unidad de su medida resueltos al leer (V95). */
public record MetaDelCasoView(
		long id,
		long casoId,
		long definicionId,
		String definicionCodigo,
		String definicionNombre,
		String unidad,
		LadoDeLaMedida lateralidad,
		BigDecimal valor,
		LocalDate fechaObjetivo,
		long creadaPor,
		Instant creadaEn,
		long version) {

	static MetaDelCasoView de(MetaDelCaso meta, MedicionDefinicionSnapshot definicion) {
		return new MetaDelCasoView(
				meta.getId(),
				meta.getCasoId(),
				meta.getDefinicionId(),
				definicion == null ? null : definicion.codigo(),
				definicion == null ? null : definicion.nombre(),
				definicion == null ? null : definicion.unidad(),
				meta.getLateralidad(),
				meta.getValor(),
				meta.getFechaObjetivo(),
				meta.getCreadaPor(),
				meta.getCreatedAt(),
				meta.getVersion());
	}
}
