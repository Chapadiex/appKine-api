package com.akine.billing.infrastructure;

import com.akine.assistant.spi.*;
import com.akine.billing.application.*;
import com.akine.billing.domain.MedioDePago;
import com.akine.organization.spi.PermissionEvaluator;
import com.akine.organization.spi.PermissionQuery;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

@Component
class CajaParaElAgente implements HerramientaDelAgente {
	private static final int TOPE = 30;
	private final PermissionEvaluator permisos;
	private final CajaService caja;
	private final MovimientoCajaService movimientos;
	private final CobroService cobros;

	CajaParaElAgente(PermissionEvaluator permisos, CajaService caja, MovimientoCajaService movimientos, CobroService cobros) {
		this.permisos = permisos; this.caja = caja; this.movimientos = movimientos; this.cobros = cobros;
	}
	/** La pregunta es por el saldo a favor o la deuda de la persona: lo responde deudas_persona, no los cobros. */
	private static final java.util.regex.Pattern PIDE_SALDO = java.util.regex.Pattern.compile(
			"\\b(a favor|saldo|anticipo|anticipos|credito|debe|deuda|deudas)\\b");

	public String nombre() { return "caja"; }
	public String descripcion() { return "Consulta cobros de una persona (si pagó, cuánto y con qué medio: cobros_persona), movimientos con su total "
			+ "(lo cobrado en el período, haya o no caja abierta) y resumen de las jornadas de caja de la sede. No consulta deuda ni datos clinicos."; }
	public String esquemaEntrada() {
		return "{\"type\":\"object\",\"additionalProperties\":false,\"required\":[\"tipo\"],\"properties\":{" +
				"\"tipo\":{\"enum\":[\"resumen\",\"movimientos\",\"cobros_persona\"],\"description\":\"Consulta a realizar\"},\"persona_id\":{\"type\":\"integer\",\"description\":\"Persona para cobros_persona\"}," +
				"\"desde\":{\"type\":\"string\",\"description\":\"Fecha inicial inclusiva\"},\"hasta\":{\"type\":\"string\",\"description\":\"Fecha final inclusiva\"}," +
				"\"medio\":{\"description\":\"Filtra medios de pago\",\"enum\":[\"EFECTIVO\",\"TRANSFERENCIA\",\"TARJETA_DEBITO\",\"TARJETA_CREDITO\",\"OTRO\"]}}}";
	}
	public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String, Object> entrada, ContextoDeConsulta ctx) {
		String tipo = EntradaDeHerramienta.texto(entrada, "tipo");
		if (!List.of("resumen", "movimientos", "cobros_persona").contains(tipo)) throw new IllegalArgumentException("Tipo invalido");
		String permiso = tipo.equals("cobros_persona") ? "cobro:register" : "caja:operate";
		if (actor.organizationId() == null || actor.consultorioId() == null) return ResultadoDeHerramienta.denegado();
		var decision = permisos.evaluate(new PermissionQuery(actor.accountId(), permiso, actor.organizationId(), actor.consultorioId(), null, Instant.now()));
		if (!decision.granted() || "OWN".equals(decision.grantedByScope()) || decision.limitadaAActividadPropia()) return ResultadoDeHerramienta.denegado();
		Object hasta = entrada.get("hasta");
		if (entrada.get("desde") != null && (hasta == null || hasta.toString().isBlank())) hasta = ctx.hoy().toString();
		Periodo p = Periodo.resolver(entrada.get("desde"), hasta, ctx, Periodo.delDia(ctx.hoy()));
		String medio = EntradaDeHerramienta.texto(entrada, "medio");
		if (medio != null) MedioDePago.valueOf(medio);
		OperatingActor op = new OperatingActor(actor.accountId(), actor.platformAdmin(), actor.organizationId(), actor.consultorioId());
		List<Map<String, Object>> filas = new ArrayList<>();
		List<String> avisos = new ArrayList<>();
		List<Map<String, Object>> totales = new ArrayList<>();
		avisos.add("Período consultado: del " + p.desde() + " al " + p.hasta() + ".");
		if (tipo.equals("cobros_persona")) {
			if (ctx.pregunta() != null && PIDE_SALDO.matcher(com.akine.platform.spi.listado.TextoDeBusqueda.plegar(ctx.pregunta())).find())
				avisos.add(ResultadoDeHerramienta.REDIRIGE + "deudas_persona.");
			Long persona = EntradaDeHerramienta.id(entrada, "persona_id");
			if (persona == null) throw new IllegalArgumentException("Falta persona_id");
			for (CobroView c : cobros.deLaPersona(op, actor.consultorioId(), persona)) {
				if (c.consultorioId() != actor.consultorioId() || c.cobradoEn().isBefore(p.desdeInstante(ctx.zona())) || !c.cobradoEn().isBefore(p.hastaInstante(ctx.zona()))) continue;
				for (CobroView.MedioView m : c.medios()) {
					if (medio != null && !medio.equals(m.medio())) continue;
					Map<String, Object> f = fecha(c.cobradoEn(), ctx);
					f.put("medio", m.medio()); f.put("monto", m.importe());
					f.put("moneda", c.moneda()); f.put("estado", c.estado()); filas.add(f);
				}
			}
		} else if (tipo.equals("movimientos")) {
			LocalDate fin = p.hasta();
			Map<String, BigDecimal[]> porMoneda = new LinkedHashMap<>();
			Map<String, Long> cuantos = new LinkedHashMap<>();
			if (fin.isAfter(p.desde().plusDays(30))) {
				fin = p.desde().plusDays(30);
				avisos.add("Movimientos limitados a 31 días, hasta el " + fin + ".");
			}
			for (LocalDate dia = p.desde(); !dia.isAfter(fin); dia = dia.plusDays(1)) {
				for (int offset = 0; ; offset += 200) {
					List<MovimientoCajaView> pagina = movimientos.buscar(op, actor.consultorioId(), null, dia, null, 200, offset);
					for (MovimientoCajaView m : pagina) {
						if (medio != null && !medio.equals(m.medio())) continue;
						Map<String, Object> f = fecha(m.registradoEn(), ctx);
						f.put("concepto", m.concepto()); f.put("medio", m.medio()); f.put("monto", m.importe());
						f.put("moneda", m.moneda()); f.put("tipo", m.tipo());
						if (m.movimientoOrigenId() != null) f.put("reversion_de", m.movimientoOrigenId());
						filas.add(f);
						// El total lo suma el código: el modelo no hace cuentas.
						BigDecimal[] suma = porMoneda.computeIfAbsent(m.medio() + "|" + m.moneda(), k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
						// Una reversión descuenta de lo que compensa: ingresos netos y egresos netos.
						switch (m.tipo()) {
							case "INGRESO" -> suma[0] = suma[0].add(m.importe());
							case "REVERSION_DE_INGRESO" -> suma[0] = suma[0].subtract(m.importe());
							case "EGRESO" -> suma[1] = suma[1].add(m.importe());
							case "REVERSION_DE_EGRESO" -> suma[1] = suma[1].subtract(m.importe());
							default -> throw new IllegalStateException("Tipo de movimiento desconocido: " + m.tipo());
						}
						cuantos.merge(m.medio() + "|" + m.moneda(), 1L, Long::sum);
					}
					if (pagina.size() < 200) break;
				}
			}
			porMoneda.forEach((clave, v) -> {
				String[] partes = clave.split("\\|");
				totales.add(new LinkedHashMap<>(Map.of("tipo", "TOTAL", "medio", partes[0], "moneda", partes[1], "ingresos", v[0],
						"egresos", v[1], "total", v[0].subtract(v[1]), "cantidad", cuantos.get(clave))));
			});
		} else {
			List<JornadaCajaView> jornadas = new ArrayList<>();
			for (int offset = 0; ; offset += 200) {
				List<JornadaCajaView> pagina = caja.historico(op, actor.consultorioId(), null, p.desde(), p.hasta(), 200, offset);
				jornadas.addAll(pagina);
				if (pagina.size() < 200) break;
			}
			Map<String, BigDecimal[]> sumas = new LinkedHashMap<>();
			Map<String, Long> cantidades = new LinkedHashMap<>();
			for (JornadaCajaView jornada : jornadas) {
				JornadaCajaView detalle = caja.ver(op, actor.consultorioId(), jornada.id());
				if ("ABIERTA".equals(detalle.estado())) avisos.add("La jornada " + detalle.id() + " está ABIERTA; sus totales pueden cambiar.");
				Map<String, Object> arqueo = new LinkedHashMap<>();
				arqueo.put("tipo", "ARQUEO"); arqueo.put("fecha", detalle.fechaNegocio().toString());
				arqueo.put("jornada_id", detalle.id()); arqueo.put("estado", detalle.estado()); arqueo.put("moneda", detalle.moneda());
				arqueo.put("saldo_inicial", detalle.saldoInicial()); arqueo.put("saldo_teorico", detalle.saldoTeorico());
				if (detalle.saldoTeoricoCierre() != null) arqueo.put("saldo_teorico_cierre", detalle.saldoTeoricoCierre());
				if (detalle.saldoDeclarado() != null) arqueo.put("saldo_declarado", detalle.saldoDeclarado());
				if (detalle.diferencia() != null) arqueo.put("diferencia", detalle.diferencia());
				if (detalle.motivoDiferencia() != null) arqueo.put("motivo_diferencia", detalle.motivoDiferencia());
				filas.add(arqueo);
				for (JornadaCajaView.TotalPorMedio total : detalle.totalesPorMedio()) {
					if (medio != null && !medio.equals(total.medio())) continue;
					Map<String, Object> f = new LinkedHashMap<>();
					f.put("fecha", detalle.fechaNegocio().toString()); f.put("dia", Periodo.dia(detalle.fechaNegocio()));
					f.put("jornada_id", detalle.id()); f.put("estado", detalle.estado()); f.put("medio", total.medio());
					f.put("moneda", detalle.moneda()); f.put("ingresos", total.ingresos()); f.put("egresos", total.egresos());
					f.put("total", total.total()); f.put("cantidad", total.cantidad()); filas.add(f);
					String clave = total.medio() + "|" + detalle.moneda();
					BigDecimal[] suma = sumas.computeIfAbsent(clave, k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO});
					suma[0] = suma[0].add(total.ingresos()); suma[1] = suma[1].add(total.egresos()); suma[2] = suma[2].add(total.total());
					cantidades.merge(clave, total.cantidad(), Long::sum);
				}
			}
			if (jornadas.isEmpty()) {
				// Sin jornada, "no encontré cobros" sería falso si se cobró por transferencia: van los totales de los movimientos.
				Map<String, Object> pedido = new LinkedHashMap<>(entrada);
				pedido.put("tipo", "movimientos");
				ResultadoDeHerramienta movs = ejecutar(actor, pedido, ctx);
				movs.filas().stream().filter(f -> "TOTAL".equals(f.get("tipo"))).forEach(totales::add);
				avisos.add(totales.isEmpty() ? "No hubo caja abierta ni movimientos registrados en el período."
						: "No hubo caja abierta en el período: los totales salen de los movimientos registrados igual (p. ej., por transferencia).");
			}
			if (jornadas.size() > 1) sumas.forEach((k, v) -> {
				String[] partes = k.split("\\|");
				totales.add(Map.of("tipo", "TOTAL", "medio", partes[0], "moneda", partes[1], "ingresos", v[0],
						"egresos", v[1], "total", v[2], "cantidad", cantidades.get(k)));
			});
		}

		if (filas.size() > TOPE) { avisos.add("Hay " + filas.size() + " resultados; muestro los primeros " + TOPE + "."); filas.subList(TOPE, filas.size()).clear(); }
		filas.addAll(0, totales);
		return new ResultadoDeHerramienta(filas, avisos, "/caja", false);
	}
	private static Map<String, Object> fecha(Instant fecha, ContextoDeConsulta ctx) {
		Map<String, Object> fila = new LinkedHashMap<>(); fila.put("fecha", Periodo.horaLocal(fecha, ctx.zona()));
		fila.put("dia", Periodo.dia(fecha.atZone(ctx.zona()).toLocalDate())); return fila;
	}
}
