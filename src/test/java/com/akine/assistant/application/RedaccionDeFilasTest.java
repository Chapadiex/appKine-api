package com.akine.assistant.application;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class RedaccionDeFilasTest {

	private static final LocalDateTime AHORA = LocalDateTime.of(2026, 12, 5, 10, 0);

	private static Map<String, Object> turno(String estado, String inicio) {
		Map<String, Object> f = new LinkedHashMap<>();
		f.put("turno_id", 9);
		f.put("dia", "sábado 05/12");
		f.put("inicio", inicio);
		f.put("persona", "Gómez, Juan");
		f.put("servicio", "Kinesiología");
		f.put("profesional", "Ana Díaz");
		f.put("estado", estado);
		return f;
	}

	@Test
	void turnos_dicen_si_vino_y_no_muestran_ids() {
		assertThat(RedaccionDeFilas.redactar(turno("AUSENTE", "2026-12-05 08:00"), AHORA))
				.isEqualTo("Gómez, Juan: sábado 05/12 a las 08:00, Kinesiología, con Ana Díaz: no vino (ausente).");
		assertThat(RedaccionDeFilas.redactar(turno("CANCELADO", "2026-12-05 08:00"), AHORA)).endsWith("turno cancelado.");
		assertThat(RedaccionDeFilas.redactar(turno("ATENDIDO", "2026-12-05 08:00"), AHORA)).endsWith("vino y fue atendido.");
		assertThat(RedaccionDeFilas.redactar(turno("RESERVADO", "2026-12-05 08:00"), AHORA))
				.endsWith("turno reservado sin llegada registrada.");
		assertThat(RedaccionDeFilas.redactar(turno("RESERVADO", "2026-12-07 08:00"), AHORA)).endsWith("turno reservado.")
				.doesNotContain("9");
	}

	@Test
	void cada_deuda_dice_su_fecha() {
		assertThat(RedaccionDeFilas.redactar(Map.of("fila", "DEUDA", "concepto", "Sesión de kinesiología",
				"dia", "martes 01/12", "saldo", "15000.00", "estado", "PENDIENTE"), AHORA))
				.isEqualTo("Sesión de kinesiología del martes 01/12: saldo $ 15.000 (pendiente).");
	}

	@Test
	void deuda_total_en_castellano() {
		assertThat(RedaccionDeFilas.redactar(Map.of("fila", "TOTAL", "deuda_abierta", 0, "deudas_abiertas", 0,
				"saldo_a_favor", "0", "neto_a_pagar", 0), AHORA)).isEqualTo("No tiene deuda.");
		assertThat(RedaccionDeFilas.redactar(Map.of("fila", "TOTAL", "deuda_abierta", 0, "saldo_a_favor", "10000.00"), AHORA))
				.isEqualTo("No tiene deuda; tiene $ 10.000 a favor.");
		assertThat(RedaccionDeFilas.redactar(Map.of("fila", "TOTAL", "deuda_abierta", "30000.00", "deudas_abiertas", 2), AHORA))
				.isEqualTo("Debe $ 30.000 (2 deudas abiertas).");
	}

	@Test
	void arancel_con_tope_y_oferta() {
		Map<String, Object> arancel = new LinkedHashMap<>();
		arancel.put("oferta", "Kinesiología");
		arancel.put("financiador", "Obra Social X");
		arancel.put("plan", "Plan A");
		arancel.put("coseguro", "6000.00");
		arancel.put("tope_mensual", 2);
		assertThat(RedaccionDeFilas.redactar(arancel, AHORA))
				.isEqualTo("Kinesiología con Obra Social X Plan A: coseguro $ 6.000, tope de 2 sesiones por mes.");
		assertThat(RedaccionDeFilas.redactar(Map.of("nombre", "Fisioterapia", "precio_particular", "15000.00",
				"admite_obra_social", true, "oferta_id", 8), AHORA))
				.isEqualTo("Fisioterapia: precio particular $ 15.000; admite obra social.");
	}

	@Test
	void desglosa_arancel_total() {
		assertThat(RedaccionDeFilas.redactar(Map.of("oferta", "Rehabilitación", "tope_mensual", 3,
				"arancel_total", 1200, "paga_la_obra_social", 800, "coseguro", 400), AHORA))
				.contains("arancel total $ 1.200: paga la obra social $ 800, coseguro $ 400");
	}

	@Test
	void datos_de_persona_sin_cobertura_es_particular() {
		Map<String, Object> f = new LinkedHashMap<>();
		f.put("persona", "Gómez, Juan");
		f.put("documento", "DNI ***002");
		f.put("es_paciente", true);
		f.put("coberturas_vigentes", List.of());
		assertThat(RedaccionDeFilas.redactar(f, AHORA)).isEqualTo("Gómez, Juan (DNI ***002): sin cobertura vigente (particular).");
	}

	@Test
	void forma_desconocida_usa_la_presentacion_generica_y_montos_con_centavos() {
		assertThat(RedaccionDeFilas.redactar(Map.of("indicador", "ocupación", "valor", "80"), AHORA)).contains("indicador: ocupación");
		assertThat(RedaccionDeFilas.plata(new BigDecimal("1234.05"))).isEqualTo("$ 1.234,05");
	}

	@Test
	void oferta_encontrada_por_su_practica_lo_dice() {
		var fila = new java.util.LinkedHashMap<String, Object>();
		fila.put("nombre", "Agentes físicos"); fila.put("incluye_practica", "Ultrasonido"); fila.put("precio_particular", "9000");
		org.assertj.core.api.Assertions.assertThat(RedaccionDeFilas.redactar(fila, null))
				.isEqualTo("Agentes físicos (incluye Ultrasonido): precio particular $ 9.000.");
	}

	@Test
	void atencionesDistinguenTurno() {
		var fila = new java.util.HashMap<String, Object>(java.util.Map.of("persona", "Elena Sol", "dia", "lunes 04/05", "hora", "11:30", "estado", "CERRADA", "profesional", "Nora Mar", "con_turno", false));
		assertThat(RedaccionDeFilas.redactar(fila, null)).isEqualTo("Elena Sol: se atendió el lunes 04/05 a las 11:30 sin turno (sesión cerrada), con Nora Mar.");
		fila.put("con_turno", true);
		assertThat(RedaccionDeFilas.redactar(fila, null)).contains("con turno");
		fila.put("servicio", "Fisioterapia");
		assertThat(RedaccionDeFilas.redactar(fila, null)).contains("a las 11:30 de Fisioterapia con turno");
	}

	@Test
	void redacta_formas_adicionales_y_prioriza_las_especificas() {
		List<Map<String, Object>> filas = List.of(
				Map.of("tipo", "autorizacion", "practica", "Movilidad", "saldo", 3, "cantidad_autorizada", 5),
				Map.of("tipo", "orden", "sesiones_prescriptas", 8, "cantidad_consumida", 2),
				Map.of("ingresos", 1250, "egresos", 200, "total", 1050, "medio", "EFECTIVO"),
				Map.of("concepto", "Servicio", "medio", "EFECTIVO", "monto", 450, "tipo", "INGRESO"),
				Map.of("medio", "TRANSFERENCIA", "monto", 300, "estado", "REGISTRADO"),
				Map.of("financiador_id", 4, "nombre", "Cobertura A", "activo", true),
				Map.of("financiador_id", 4, "financiador", "Cobertura A", "plan", "B", "activo", true),
				Map.of("codigo", "P1", "nombre", "Prueba", "activa", true),
				Map.of("nombre", "Pack", "precio", 1500, "creditos", 4, "vigencia_dias", 30),
				Map.of("inicio", "2026-01-02 09:00", "dia", "viernes", "hora", "09:00", "profesional", "Ada", "oferta", "Sesión"),
				Map.of("profesional_id", 7, "profesional", "Ada"),
				Map.of("espacio", "Sala A", "capacidad", 2, "tipo", "BOX", "activo", true),
				Map.of("notificacion_id", 1, "dia", "lunes", "estado", "ENVIADA", "canal", "EMAIL"),
				Map.of("pase_id", 6, "producto", "Pack", "disponibles", 3, "usados", 1),
				Map.of("pase_id", 6, "tipo", "CONSUMO", "cantidad", -1, "saldo_resultante", 3),
				Map.of("persona_id", 2, "estado", "ACTIVO", "fecha", "2026-01-02 09:00", "dia", "viernes"),
				Map.of("numero_caso", 4, "estado", "ABIERTO", "oferta", "Sesión"),
				Map.of("seccion", "Caja", "indicador", "Ingresos", "valor", 500),
				Map.of("persona", "Ada", "total_adeudado", 1200, "deudas_abiertas", 2),
				Map.of("total_adeudado_ars", 1200, "deudores_ars", 2),
				Map.of("clase_id", 9, "clase", "Estiramiento", "estado_clase", "PROGRAMADA"));
		List<String> comienzos = List.of("Autorización:", "Orden:", "Caja:", "Movimiento de caja:", "Cobro:",
				"Catálogo:", "Catálogo:", "Práctica:", "Producto:", "Disponibilidad:", "Profesional:",
				"Espacio:", "Notificación:", "Pase:", "Movimiento de pase:", "Portal:", "Caso:", "Reporte:",
				"Deuda:", "En total deben $ 1.200 entre 2 personas.", "Clase:");
		for (int i = 0; i < filas.size(); i++)
			assertThat(RedaccionDeFilas.redactar(filas.get(i), AHORA)).startsWith(comienzos.get(i));
		assertThat(RedaccionDeFilas.redactar(filas.get(0), AHORA)).contains("saldo 3", "autorizadas 5");
		assertThat(RedaccionDeFilas.redactar(filas.get(3), AHORA)).contains("monto $ 450");
		assertThat(RedaccionDeFilas.redactar(Map.of("clase_id", 9, "clase", "Yoga", "persona", "Ada"), AHORA))
				.startsWith("Ada: Yoga");
	}

	@Test
	void datos_de_persona_nombra_sus_coberturas_vigentes() {
		Map<String, Object> f = new java.util.LinkedHashMap<>();
		f.put("persona", "Ferro, Elvira"); f.put("documento", "DNI ***009"); f.put("es_paciente", true);
		f.put("coberturas_vigentes", List.of(Map.of("financiador", "Mutual Uno", "plan", "Plan A", "afiliado", "***45")));
		assertThat(RedaccionDeFilas.redactar(f, null)).isEqualTo("Ferro, Elvira (DNI ***009): cobertura Mutual Uno Plan A, afiliado ***45.");
	}
	@Test
	void un_codigo_con_guiones_bajos_se_lee_en_castellano() {
		assertThat(RedaccionDeFilas.redactar(java.util.Map.of("persona_id", 66, "fecha", "2026-12-05", "estado", "SIN_INVITAR"), null))
				.contains("sin invitar").doesNotContain("SIN_INVITAR");
	}

	@Test
	void resumen_de_deudores_por_moneda() {
		Map<String, Object> r = new LinkedHashMap<>();
		r.put("deudores_ars", 3L);
		r.put("total_adeudado_ars", "45000.00");
		assertThat(RedaccionDeFilas.redactar(r, AHORA)).isEqualTo("En total deben $ 45.000 entre 3 personas.");
		r.put("deudores_usd", 1L);
		r.put("total_adeudado_usd", "50");
		assertThat(RedaccionDeFilas.redactar(r, AHORA))
				.isEqualTo("En total deben $ 45.000 entre 3 personas. En total se deben $ 50 USD, de 1 persona.");
	}

	@Test
	void deuda_de_una_persona_en_varias_monedas() {
		Map<String, Object> r = new LinkedHashMap<>();
		r.put("deuda_abierta_ars", "30000.00");
		r.put("deudas_abiertas_ars", 2);
		r.put("saldo_a_favor_ars", 0);
		r.put("neto_a_pagar_ars", "30000.00");
		r.put("deuda_abierta_usd", 0);
		r.put("deudas_abiertas_usd", 0);
		r.put("saldo_a_favor_usd", "20");
		r.put("neto_a_pagar_usd", 0);
		assertThat(RedaccionDeFilas.redactar(r, AHORA))
				.isEqualTo("En ARS: debe $ 30.000 (2 deudas abiertas). En USD: no tiene deuda; tiene $ 20 USD a favor.");
	}

	@Test
	void resumen_del_precio_particular_sin_repetir_la_actividad() {
		assertThat(RedaccionDeFilas.redactar(Map.of("precio_particular", "15000.00", "moneda", "ARS",
				"admite_obra_social", true), AHORA)).isEqualTo("Precio particular $ 15.000; admite obra social.");
		// Sin precio vigente la clave no viaja: el resumen descarta los nulos.
		assertThat(RedaccionDeFilas.redactar(Map.of("moneda", "ARS", "admite_obra_social", false), AHORA))
				.isEqualTo("Sin precio particular cargado.");
	}

	@Test
	void resumen_de_egresos_por_estado_y_moneda() {
		Map<String, Object> r = new LinkedHashMap<>();
		r.put("importe_confirmado_ars", "20000.00");
		r.put("saldo_pendiente_confirmado_ars", "5000.00");
		r.put("importe_pagado_usd", "100");
		r.put("saldo_pendiente_pagado_usd", 0);
		assertThat(RedaccionDeFilas.redactar(r, AHORA)).isEqualTo("Total de egresos: en estado confirmado, importe "
				+ "$ 20.000 y saldo pendiente $ 5.000; en estado pagado, importe $ 100 USD y saldo pendiente $ 0 USD.");
	}

	@Test
	void la_cuenta_del_financiador_no_afirma_una_moneda() {
		Map<String, Object> r = new LinkedHashMap<>();
		r.put("presentado", "100000.00");
		r.put("debitado", "2500.50");
		r.put("retenido", 0);
		r.put("cobrado", "60000");
		r.put("saldo", "37499.50");
		r.put("sin_presentar", "8000");
		r.put("prestaciones_sin_presentar", 4);
		assertThat(RedaccionDeFilas.redactar(r, AHORA)).isEqualTo("Estado de cuenta del financiador: presentado 100.000, "
				+ "debitado 2.500,50, retenido 0, cobrado 60.000, saldo 37.499,50, sin presentar 8.000 "
				+ "(prestaciones sin presentar: 4).").doesNotContain("$", "ARS");
	}

	/** Una fila por plantilla, con la forma que emite la herramienta: cada una elige la suya y no otra. */
	@Test
	void despues_de_unificar_persona_cada_fila_sigue_eligiendo_su_plantilla() {
		assertThat(redactada("turno_id", 9, "persona_id", 2, "persona", "Ada Sol", "inicio", "2026-12-05 08:00",
				"dia", "sábado 05/12", "estado", "ATENDIDO", "servicio", "Kinesio", "profesional", "Nora"))
				.isEqualTo("Ada Sol: sábado 05/12 a las 08:00, Kinesio, con Nora: vino y fue atendido.");
		assertThat(redactada("persona_id", 2, "persona", "Ada Sol", "inicio", "2026-12-05 08:00", "dia", "sábado 05/12",
				"estado", "CERRADA", "con_turno", true))
				.isEqualTo("Ada Sol: se atendió el sábado 05/12 con turno (sesión cerrada).");
		assertThat(redactada("persona_id", 2, "persona", "Ada Sol", "practica", "TENS", "dia", "lunes 04/05"))
				.isEqualTo("Ada Sol: TENS, el lunes 04/05.");
		assertThat(redactada("clase_id", 9, "clase", "Yoga", "actividad", "Yoga", "inicio", "2026-12-05 08:00",
				"dia", "sábado 05/12", "estado_clase", "REALIZADA", "persona", "Ada Sol", "resultado", "PRESENTE"))
				.isEqualTo("Ada Sol: Yoga, sábado 05/12: presente.");
		assertThat(redactada("clase_id", 9, "clase", "Yoga", "estado_clase", "REALIZADA")).startsWith("Clase: ");
		assertThat(redactada("persona_id", 2, "persona", "Ada Sol", "documento", "DNI ***456"))
				.isEqualTo("Ada Sol (DNI ***456).");
		assertThat(redactada("persona_id", 2, "persona", "Ada Sol", "documento", "DNI ***456", "es_paciente", false,
				"estado", "ACTIVO", "coberturas_vigentes", List.of()))
				.isEqualTo("Ada Sol (DNI ***456): sin cobertura vigente (particular).");
		assertThat(redactada("persona_id", 2, "sede_id", 3, "persona", "Ada Sol", "total_adeudado", 1200,
				"deudas_abiertas", 2, "moneda", "ARS"))
				.isEqualTo("Deuda: nombre Ada Sol, debe $ 1.200, deudas abiertas 2.");
		assertThat(redactada("nombre", "Kinesio", "precio_particular", 9000))
				.isEqualTo("Kinesio: precio particular $ 9.000.");
		assertThat(redactada("financiador_id", 4, "nombre", "Mutual Uno", "activo", true))
				.isEqualTo("Catálogo: nombre Mutual Uno, activo sí.");
		assertThat(redactada("codigo", "P1", "nombre", "TENS", "activa", true))
				.isEqualTo("Práctica: nombre TENS, codigo P1, activa sí.");
		assertThat(redactada("nombre", "Pack", "precio", 1500, "creditos", 4, "vigencia_dias", 30))
				.startsWith("Producto: nombre Pack, precio $ 1.500");
	}

	private static String redactada(Object... pares) {
		Map<String, Object> fila = new LinkedHashMap<>();
		for (int i = 0; i < pares.length; i += 2) fila.put((String) pares[i], pares[i + 1]);
		return RedaccionDeFilas.redactar(fila, AHORA);
	}
}
