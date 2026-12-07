package com.akine.assistant.application;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Plantillas en castellano para la respuesta que arma el codigo con las filas de una herramienta (cuando
 * la redaccion del modelo no paso el verificador o se agoto el plazo). No agrega datos: cada valor sale de
 * la fila. Reconoce la forma de la fila por sus campos; si no la reconoce, usa
 * {@link VerificadorDeRespuesta#presentar}.
 */
final class RedaccionDeFilas {

	private static final DateTimeFormatter INICIO = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

	private RedaccionDeFilas() {
	}

	/** Una linea por fila. {@code ahora} distingue un turno reservado que ya paso de uno por venir. */
	static String redactar(Map<String, Object> fila, LocalDateTime ahora) {
		try {
			String texto = plantilla(fila, ahora);
			return texto != null ? texto : VerificadorDeRespuesta.presentar(fila);
		}
		catch (RuntimeException e) {
			// Una fila con una forma inesperada no puede romper la respuesta: queda la presentacion generica.
			return VerificadorDeRespuesta.presentar(fila);
		}
	}

	private static String plantilla(Map<String, Object> f, LocalDateTime ahora) {
		String especial = formasAdicionales(f);
		if (especial != null) return especial;
		if (f.containsKey("con_turno") && f.containsKey("persona") && f.containsKey("estado")) return atencion(f);
		if (f.containsKey("paciente") && f.containsKey("estado") && f.containsKey("inicio")) return turno(f, ahora);
		if ("TOTAL".equals(f.get("fila")) && f.containsKey("deuda_abierta")) return totalDeDeuda(f);
		if (f.containsKey("concepto") && f.containsKey("saldo")) return deuda(f);
		if (f.containsKey("tope_mensual") || f.containsKey("a_cobrar_al_paciente")) return arancel(f);
		if (f.containsKey("precio_particular") && f.containsKey("nombre")) return oferta(f);
		if (f.containsKey("practica") && f.containsKey("persona")) return practica(f);
		if (f.containsKey("participante") && f.containsKey("clase")) return participante(f);
		if (f.containsKey("es_paciente") || f.containsKey("coberturas_vigentes")) return datosDePersona(f);
		if (f.containsKey("nombre") && f.containsKey("documento") && f.size() <= 3) return persona(f);
		return null;
	}

	private static String formasAdicionales(Map<String, Object> f) {
		if ("TOTAL_DEUDORES".equals(f.get("fila")))
			return "En total deben " + plata(numero(f.get("total_adeudado")))
					+ (f.get("moneda") == null || "ARS".equals(f.get("moneda")) ? "" : " " + f.get("moneda")) + " entre " + f.get("deudores") + " personas.";
		if (f.containsKey("total_adeudado") && f.containsKey("nombre"))
			return partes(f, "Deuda", "nombre", "total_adeudado", "deudas_abiertas");
		if ("autorizacion".equals(f.get("tipo")) || "orden".equals(f.get("tipo")))
			return partes(f, "autorizacion".equals(f.get("tipo")) ? "Autorización" : "Orden", "practica", "financiador", "plan", "estado", "cantidad_autorizada", "sesiones_prescriptas", "cantidad_consumida", "saldo", "dia_vigencia_desde", "dia_vigencia_hasta");
		if (f.containsKey("ingresos") && f.containsKey("egresos"))
			return partes(f, "Caja", "dia", "medio", "ingresos", "egresos", "total", "cantidad", "estado");
		if (f.containsKey("medio") && f.containsKey("monto"))
			return partes(f, f.containsKey("concepto") ? "Movimiento de caja" : "Cobro", "dia", "tipo", "concepto", "medio", "monto", "estado", "reversion_de");
		if (f.containsKey("pase_id") && f.containsKey("disponibles"))
			return partes(f, "Pase", "pase_id", "producto", "estado", "vigencia_desde", "vigencia_hasta", "creditos_iniciales", "usados", "disponibles", "precio");
		if (f.containsKey("pase_id") && f.containsKey("saldo_resultante"))
			return partes(f, "Movimiento de pase", "pase_id", "dia", "tipo", "cantidad", "saldo_resultante");
		if (f.containsKey("notificacion_id")) return partes(f, "Notificación", "dia", "canal", "destinatario", "estado", "error");
		if (f.containsKey("numero_caso")) return partes(f, "Caso", "numero_caso", "oferta", "estado", "dia");
		if (f.containsKey("seccion") && f.containsKey("indicador") && f.containsKey("valor")) return partes(f, "Reporte", "seccion", "indicador", "valor");
		if (f.containsKey("clase_id") && !f.containsKey("participante")) return partes(f, "Clase", "clase", "actividad", "dia", "hora", "estado_clase", "resultado");
		if (f.containsKey("persona_id") && f.containsKey("fecha") && f.containsKey("estado") && f.size() <= 4)
			return partes(f, "Portal", "estado", "dia");
		if (f.containsKey("espacio") && f.containsKey("capacidad")) return partes(f, "Espacio", "espacio", "tipo", "capacidad", "activo");
		if (f.containsKey("profesional_id") && f.containsKey("profesional")) return partes(f, "Profesional", "profesional");
		if (f.containsKey("inicio") && f.containsKey("oferta") && f.containsKey("profesional") && !f.containsKey("estado"))
			return partes(f, "Disponibilidad", "dia", "hora", "oferta", "profesional", "box");
		if (f.containsKey("financiador_id") && f.containsKey("activo")) return partes(f, "Catálogo", "nombre", "financiador", "plan", "activo");
		if (f.containsKey("codigo") && f.containsKey("activa")) return partes(f, "Práctica", "nombre", "codigo", "activa", "vigencia_desde", "vigencia_hasta");
		if (f.containsKey("creditos") && f.containsKey("vigencia_dias")) return partes(f, "Producto", "nombre", "precio", "creditos", "vigencia_dias", "activo");
		return null;
	}

	private static String partes(Map<String, Object> f, String titulo, String... campos) {
		List<String> valores = new ArrayList<>();
		for (String campo : campos) {
			Object valor = f.get(campo);
			if (valor == null) continue;
			String etiqueta = switch (campo) {
				case "dia_vigencia_desde", "vigencia_desde" -> "desde";
				case "dia_vigencia_hasta", "vigencia_hasta" -> "hasta";
				case "cantidad_autorizada" -> "autorizadas";
				case "cantidad_consumida" -> "consumidas";
				case "sesiones_prescriptas" -> "sesiones prescriptas";
				case "total_adeudado" -> "debe";
				case "saldo_resultante" -> "saldo resultante";
				case "pase_id" -> "número";
				default -> campo.replace('_', ' ');
			};
			String presentado = switch (campo) {
				case "total_adeudado", "ingresos", "egresos", "total", "monto", "precio" -> plata(numero(valor))
						+ (f.get("moneda") == null || "ARS".equals(f.get("moneda")) ? "" : " " + f.get("moneda"));
				case "activo", "activa" -> Boolean.TRUE.equals(valor) ? "sí" : "no";
				case "vigencia_desde", "vigencia_hasta" -> dia(valor);
				// Un código como SIN_INVITAR se lee "sin invitar".
				default -> valor instanceof String c && c.matches("[A-Z]+(_[A-Z]+)+") ? c.replace('_', ' ').toLowerCase(Locale.ROOT) : texto(valor);
			};
			valores.add(etiqueta + " " + presentado);
		}
		return titulo + ": " + String.join(", ", valores) + ".";
	}

	private static String dia(Object valor) {
		String s = texto(valor);
		try { return com.akine.assistant.spi.Periodo.dia(java.time.LocalDate.parse(s.substring(0, 10))); }
		catch (RuntimeException e) { return s; }
	}

	private static String atencion(Map<String, Object> f) {
		StringBuilder sb = new StringBuilder(texto(f.get("persona"))).append(": se atendió");
		if (f.get("dia") != null) sb.append(" el ").append(f.get("dia"));
		if (f.get("hora") != null) sb.append(" a las ").append(f.get("hora"));
		if (f.get("servicio") != null) sb.append(" de ").append(f.get("servicio"));
		if (f.get("con_turno") instanceof Boolean conTurno) sb.append(conTurno ? " con turno" : " sin turno");
		if (f.get("estado") != null) sb.append(" (sesión ").append(texto(f.get("estado")).toLowerCase(Locale.ROOT)).append(')');
		if (f.get("profesional") != null) sb.append(", con ").append(f.get("profesional"));
		return sb.append('.').toString();
	}

	private static String turno(Map<String, Object> f, LocalDateTime ahora) {
		String estado = texto(f.get("estado")).toUpperCase(Locale.ROOT);
		boolean paso = paso(f.get("inicio"), ahora);
		String situacion = switch (estado) {
			case "AUSENTE" -> "no vino (ausente)";
			case "CANCELADO", "CANCELADA" -> "turno cancelado";
			case "ATENDIDO", "ATENDIDA" -> "vino y fue atendido";
			case "PRESENTE" -> "vino (presente)";
			case "EN_ATENCION" -> "vino, está en atención";
			case "RETIRADO", "RETIRADA" -> "se retiró";
			case "RESERVADO", "CONFIRMADO" -> paso ? "turno " + estado.toLowerCase(Locale.ROOT)
					+ " sin llegada registrada" : "turno " + estado.toLowerCase(Locale.ROOT);
			default -> "estado " + estado.toLowerCase(Locale.ROOT);
		};
		StringBuilder sb = new StringBuilder(texto(f.get("paciente"))).append(": ");
		sb.append(f.get("dia") != null ? f.get("dia") : f.get("inicio"));
		String hora = hora(f.get("inicio"));
		if (hora != null) sb.append(" a las ").append(hora);
		if (f.get("servicio") != null) sb.append(", ").append(f.get("servicio"));
		if (f.get("profesional") != null) sb.append(", con ").append(f.get("profesional"));
		return sb.append(": ").append(situacion).append('.').toString();
	}

	private static String totalDeDeuda(Map<String, Object> f) {
		BigDecimal deuda = numero(f.get("deuda_abierta"));
		BigDecimal aFavor = numero(f.get("saldo_a_favor"));
		List<String> partes = new ArrayList<>();
		if (deuda.signum() > 0) {
			Object cuantas = f.get("deudas_abiertas");
			partes.add("Debe " + plata(deuda) + (cuantas == null ? "" : " (" + cuantas + " deudas abiertas)"));
		}
		else partes.add("No tiene deuda");
		if (aFavor.signum() > 0) partes.add("tiene " + plata(aFavor) + " a favor");
		if (f.get("neto_a_pagar") != null && deuda.signum() > 0 && aFavor.signum() > 0)
			partes.add("neto a pagar " + plata(numero(f.get("neto_a_pagar"))));
		String texto = String.join("; ", partes) + ".";
		return f.get("persona") == null ? texto : f.get("persona") + ": " + Character.toLowerCase(texto.charAt(0)) + texto.substring(1);
	}

	private static String deuda(Map<String, Object> f) {
		StringBuilder sb = new StringBuilder(texto(f.get("concepto")));
		if (f.get("dia_devengada") != null) sb.append(" del ").append(f.get("dia_devengada"));
		sb.append(": saldo ").append(plata(numero(f.get("saldo"))));
		if (f.get("estado") != null) sb.append(" (").append(texto(f.get("estado")).toLowerCase(Locale.ROOT)).append(')');
		return sb.append('.').toString();
	}

	private static String arancel(Map<String, Object> f) {
		List<String> partes = new ArrayList<>();
		if (f.get("oferta") != null) partes.add(texto(f.get("oferta")));
		if (f.get("plan") != null || f.get("financiador") != null)
			partes.add("con " + String.join(" ", List.of(texto(f.get("financiador")), texto(f.get("plan"))).stream()
					.filter(s -> !s.isBlank()).toList()));
		List<String> montos = new ArrayList<>();
		if (f.get("precio_particular") != null) montos.add("precio particular " + plata(numero(f.get("precio_particular"))));
		if (f.get("arancel_total") != null) montos.add("arancel total " + plata(numero(f.get("arancel_total"))) + ":");
		if (f.get("paga_la_obra_social") != null) montos.add("paga la obra social " + plata(numero(f.get("paga_la_obra_social"))));
		if (f.get("coseguro") != null) montos.add("coseguro " + plata(numero(f.get("coseguro"))));
		if (f.get("a_cobrar_al_paciente") != null) montos.add("a cobrar al paciente " + plata(numero(f.get("a_cobrar_al_paciente"))));
		if (f.get("tope_mensual") != null) montos.add("tope de " + f.get("tope_mensual") + " sesiones por mes");
		if (f.get("sesiones_cubiertas_en_el_mes") != null)
			montos.add(f.get("sesiones_cubiertas_en_el_mes") + " sesiones cubiertas este mes");
		if (f.get("motivo_particular") != null) montos.add(texto(f.get("motivo_particular")));
		return String.join(" ", partes) + (montos.isEmpty() ? "" : ": " + String.join(", ", montos).replace(":, ", ": ")) + ".";
	}

	private static String oferta(Map<String, Object> f) {
		String obra = Boolean.TRUE.equals(f.get("admite_obra_social")) || "true".equals(texto(f.get("admite_obra_social")))
				? "; admite obra social" : "";
		String incluye = f.get("incluye_practica") == null ? "" : " (incluye " + f.get("incluye_practica") + ")";
		return f.get("nombre") + incluye + ": precio particular " + plata(numero(f.get("precio_particular"))) + obra + ".";
	}

	private static String practica(Map<String, Object> f) {
		StringBuilder sb = new StringBuilder(texto(f.get("persona"))).append(": ").append(f.get("practica"));
		if (f.get("zona") != null) sb.append(" en ").append(texto(f.get("zona")).toLowerCase(Locale.ROOT));
		Object cuando = f.get("dia") != null ? f.get("dia") : f.get("fecha");
		if (cuando != null) sb.append(", el ").append(cuando);
		return sb.append('.').toString();
	}

	private static String participante(Map<String, Object> f) {
		StringBuilder sb = new StringBuilder(texto(f.get("participante"))).append(": ").append(f.get("clase"));
		if (f.get("dia") != null) sb.append(", ").append(f.get("dia"));
		if (f.get("resultado") != null) sb.append(": ").append(texto(f.get("resultado")).toLowerCase(Locale.ROOT));
		return sb.append('.').toString();
	}

	private static String datosDePersona(Map<String, Object> f) {
		StringBuilder sb = new StringBuilder(texto(f.get("nombre")));
		if (f.get("documento") != null) sb.append(" (").append(f.get("documento")).append(')');
		if (f.get("financiador") != null) {
			sb.append(": cobertura ").append(f.get("financiador"));
			if (f.get("plan") != null) sb.append(' ').append(f.get("plan"));
			if (f.get("afiliado") != null) sb.append(", afiliado ").append(f.get("afiliado"));
		}
		else if (f.containsKey("coberturas_vigentes") || f.containsKey("es_paciente")) {
			Object c = f.get("coberturas_vigentes");
			boolean sin = c == null || (c instanceof Iterable<?> l && !l.iterator().hasNext()) || "0".equals(texto(c));
			if (sin) sb.append(": sin cobertura vigente (particular)");
			else if (c instanceof Iterable<?> lista) {
				List<String> coberturas = new ArrayList<>();
				for (Object e : lista) if (e instanceof Map<?, ?> m && m.get("financiador") != null) {
					String una = texto(m.get("financiador")) + (m.get("plan") == null ? "" : " " + texto(m.get("plan")));
					if (m.get("afiliado") != null) una += ", afiliado " + texto(m.get("afiliado"));
					if (Boolean.TRUE.equals(m.get("credencial_vencida"))) una += " (credencial vencida)";
					coberturas.add(una);
				}
				if (!coberturas.isEmpty()) sb.append(coberturas.size() == 1 ? ": cobertura " : ": coberturas ").append(String.join("; ", coberturas));
			}
		}
		return sb.append('.').toString();
	}

	private static String persona(Map<String, Object> f) {
		return f.get("nombre") + " (" + f.get("documento") + ").";
	}

	private static boolean paso(Object inicio, LocalDateTime ahora) {
		if (inicio == null || ahora == null) return false;
		try {
			return LocalDateTime.parse(texto(inicio), INICIO).isBefore(ahora);
		}
		catch (DateTimeParseException e) {
			return false;
		}
	}

	private static String hora(Object inicio) {
		String s = texto(inicio);
		return s.matches(".*[ T]\\d{2}:\\d{2}(:\\d{2})?$") ? s.replaceFirst("^.*[ T](\\d{2}:\\d{2})(:\\d{2})?$", "$1") : null;
	}

	private static BigDecimal numero(Object valor) {
		if (valor == null) return BigDecimal.ZERO;
		return new BigDecimal(texto(valor).replace(",", "."));
	}

	/** "$ 18.000" o "$ 18.000,50". */
	static String plata(BigDecimal monto) {
		BigDecimal m = monto.stripTrailingZeros();
		String entero = String.format(Locale.ROOT, "%,d", m.abs().toBigInteger()).replace(',', '.');
		String decimales = m.scale() > 0 ? String.format(Locale.ROOT, ",%02d",
				m.abs().remainder(BigDecimal.ONE).movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).intValue()) : "";
		return (m.signum() < 0 ? "-$ " : "$ ") + entero + decimales;
	}

	private static String texto(Object valor) {
		return Objects.toString(valor, "");
	}
}
