package com.akine.assistant.application;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Abre a los tests de las herramientas de otros modulos la lectura que hace el agente de sus advertencias. */
public final class LecturaDeVigencia {
	private LecturaDeVigencia() {
	}

	/** La fecha de "Datos vigentes al" que reconoce {@link PeriodoDeLaPregunta}, o {@code null}. */
	public static LocalDate fecha(List<String> avisos) {
		return avisos.stream().map(PeriodoDeLaPregunta::vigencia).filter(Objects::nonNull).findFirst().orElse(null);
	}

	/** El control de cobertura de {@link AgenteDelAsistente}: periodo declarado que no cubre el pedido. */
	public static boolean descartaLasFilas(String pregunta, Map<String, Object> entrada, List<String> avisos, LocalDate hoy) {
		PeriodoDeLaPregunta pedido = Objects.requireNonNull(PeriodoDeLaPregunta.extraer(pregunta, hoy), "sin periodo: " + pregunta);
		PeriodoDeLaPregunta consultado = PeriodoDeLaPregunta.consultado(entrada, avisos, hoy);
		return consultado != null && !consultado.cubre(pedido);
	}
}
