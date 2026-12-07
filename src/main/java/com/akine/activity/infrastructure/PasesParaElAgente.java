package com.akine.activity.infrastructure;

import com.akine.activity.application.OperatingActor;
import com.akine.activity.application.PaseView;
import com.akine.activity.application.VentaDePaseService;
import com.akine.assistant.spi.*;
import com.akine.organization.spi.PermissionEvaluator;
import com.akine.organization.spi.PermissionQuery;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
class PasesParaElAgente implements HerramientaDelAgente {
	private static final int TOPE = 30;
	private final VentaDePaseService servicio;
	private final PermissionEvaluator permisos;

	PasesParaElAgente(VentaDePaseService servicio, PermissionEvaluator permisos) {
		this.servicio = servicio;
		this.permisos = permisos;
	}

	@Override
	public boolean diferida() {
		return true;
	}

	public String nombre() { return "pases"; }
	public String descripcion() {
		return "Consulta pases, vigencia, créditos y movimientos de una persona en la sede. No consulta precios del catálogo de productos.";
	}
	public String esquemaEntrada() {
		return "{\"type\":\"object\",\"additionalProperties\":false,\"required\":[\"persona_id\"],\"properties\":{" 
				+ "\"persona_id\":{\"type\":\"integer\",\"minimum\":1},\"incluir\":{\"type\":\"string\",\"enum\":[\"resumen\",\"movimientos\"]},"
				+ "\"desde\":{\"type\":\"string\"},\"hasta\":{\"type\":\"string\"}}}";
	}

	public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String, Object> entrada, ContextoDeConsulta ctx) {
		if (actor.organizationId() == null || actor.consultorioId() == null) return ResultadoDeHerramienta.denegado();
		var decision = permisos.evaluate(new PermissionQuery(actor.accountId(), "pase:read", actor.organizationId(),
				actor.consultorioId(), null, Instant.now()));
		if (!decision.granted() || decision.limitadaAActividadPropia() || "OWN".equals(decision.grantedByScope())
				|| decision.viaSupportAccess()) return ResultadoDeHerramienta.denegado();
		Long persona = EntradaDeHerramienta.id(entrada, "persona_id");
		if (persona == null) throw new IllegalArgumentException("persona_id es obligatorio");
		String incluir = EntradaDeHerramienta.texto(entrada, "incluir");
		if (incluir != null && !List.of("resumen", "movimientos").contains(incluir))
			throw new IllegalArgumentException("Valor de incluir no reconocido");
		Periodo periodo = Periodo.resolver(entrada.get("desde"), entrada.get("hasta"), ctx, null);
		var operador = new OperatingActor(actor.accountId(), actor.platformAdmin(), actor.organizationId(), actor.consultorioId());
		List<PaseView> pases = servicio.deLaPersona(operador, actor.consultorioId(), persona);
		List<Map<String, Object>> filas = new ArrayList<>();
		List<String> avisos = new ArrayList<>();
		if (periodo != null) avisos.add("Período consultado: del " + periodo.desde() + " al " + periodo.hasta() + ".");
		else avisos.add("Sin período: se consultan pases de todos los estados y fechas.");
		long total = 0;
		for (PaseView pase : pases) {
			if (!"movimientos".equals(incluir)) {
				if (periodo != null && (pase.vigenciaDesde().isAfter(periodo.hasta()) || pase.vigenciaHasta().isBefore(periodo.desde()))) continue;
				total++;
				if (filas.size() < TOPE) {
					Map<String, Object> fila = new LinkedHashMap<>();
					fila.put("pase_id", pase.id()); fila.put("persona_id", persona); fila.put("producto", pase.nombre()); fila.put("estado", pase.estado());
					fila.put("vigente", pase.vigente()); fila.put("vigencia_desde", pase.vigenciaDesde().toString());
					fila.put("vigencia_hasta", pase.vigenciaHasta().toString()); fila.put("creditos_iniciales", pase.creditosIniciales());
					fila.put("usados", pase.creditosUsados()); fila.put("disponibles", pase.creditosDisponibles());
					fila.put("precio", pase.precio()); fila.put("moneda", pase.moneda()); filas.add(fila);
				}
			} else {
				int pagina = 0;
				org.springframework.data.domain.Page<com.akine.activity.application.MovimientoPaseView> movimientos;
				do {
					movimientos = servicio.movimientos(operador, actor.consultorioId(), pase.id(), pagina++, 100);
					for (var movimiento : movimientos) {
						var fecha = movimiento.ocurridoEn().atZone(ctx.zona()).toLocalDate();
						if (periodo != null && (fecha.isBefore(periodo.desde()) || fecha.isAfter(periodo.hasta()))) continue;
						total++;
						if (filas.size() < TOPE) {
							Map<String, Object> fila = new LinkedHashMap<>();
							fila.put("pase_id", pase.id()); fila.put("persona_id", persona); fila.put("producto", pase.nombre()); fila.put("fecha", Periodo.horaLocal(movimiento.ocurridoEn(), ctx.zona()));
							fila.put("dia", Periodo.dia(fecha)); fila.put("tipo", movimiento.tipo());
							fila.put("cantidad", movimiento.cantidad()); fila.put("saldo_resultante", movimiento.saldoResultante()); filas.add(fila);
						}
					}
				} while (movimientos.hasNext());
			}
		}
		if (total > TOPE) avisos.add("Hay " + total + " resultados; muestro los primeros " + TOPE + ".");
		return new ResultadoDeHerramienta(filas, avisos, "/pases", false);
	}
}
