package com.akine.resource.infrastructure;

import com.akine.assistant.spi.*;
import com.akine.organization.spi.*;
import com.akine.resource.application.*;
import org.springframework.stereotype.Component;
import java.time.Instant;
import java.util.*;

@Component
class HorariosParaElAgente implements HerramientaDelAgente {
	private final DisponibilidadService disponibilidad;
	private final ExcepcionService excepciones;
	private final CalendarioService calendario;
	private final PermissionEvaluator permisos;

	HorariosParaElAgente(DisponibilidadService disponibilidad, ExcepcionService excepciones,
			CalendarioService calendario, PermissionEvaluator permisos) {
		this.disponibilidad = disponibilidad; this.excepciones = excepciones;
		this.calendario = calendario; this.permisos = permisos;
	}
	@Override
	public boolean diferida() {
		return true;
	}

	public String nombre() { return "horarios"; }
	public String descripcion() { return "Consulta horarios semanales de un profesional, excepciones de sede o profesional y feriados de la sede; no son turnos disponibles."; }
	public String esquemaEntrada() {
		return "{\"type\":\"object\",\"additionalProperties\":false,\"required\":[\"tipo\"],\"properties\":{" +
				"\"tipo\":{\"type\":\"string\",\"enum\":[\"semanal\",\"excepciones\",\"feriados\"]}," +
				"\"profesional_id\":{\"type\":\"integer\",\"minimum\":1,\"description\":\"ID de membresía del profesional; obligatorio para semanal\"}," +
				"\"desde\":{\"type\":\"string\"},\"hasta\":{\"type\":\"string\"}}}";
	}
	public boolean disponiblePara(ActorDelAsistente actor) {
		if (actor.organizationId() == null || actor.consultorioId() == null) return false;
		var d = permisos.evaluate(new PermissionQuery(actor.accountId(), "colaborador:read", actor.organizationId(), actor.consultorioId(), null, Instant.now()));
		return d.granted() && !d.limitadaAActividadPropia() && !"OWN".equals(d.grantedByScope());
	}
	public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String, Object> entrada, ContextoDeConsulta ctx) {
		if (!disponiblePara(actor)) return ResultadoDeHerramienta.denegado();
		String tipo = EntradaDeHerramienta.texto(entrada, "tipo");
		if (tipo == null || !List.of("semanal", "excepciones", "feriados").contains(tipo)) throw new IllegalArgumentException("tipo inválido");
		Long profesional = EntradaDeHerramienta.id(entrada, "profesional_id");
		if ("semanal".equals(tipo) && profesional == null) throw new IllegalArgumentException("Se requiere profesional_id");
		var periodo = Periodo.resolver(entrada.get("desde"), entrada.get("hasta"), ctx, Periodo.delDia(ctx.hoy()));
		var operador = new OperatingActor(actor.accountId(), actor.platformAdmin(), actor.organizationId(), actor.consultorioId(), actor.roleCode());
		List<Map<String, Object>> filas = new ArrayList<>();
		switch (tipo) {
			case "semanal" -> disponibilidad.listar(operador, actor.consultorioId(), profesional).stream()
					.filter(b -> !b.vigenciaDesde().isAfter(periodo.hasta()) && (b.vigenciaHasta() == null || b.vigenciaHasta().isAfter(periodo.desde())))
					.forEach(b -> { var f = new LinkedHashMap<String, Object>(); f.put("profesional_id", profesional); f.put("dia_semana", b.diaSemana()); f.put("hora_desde", b.horaDesde().toString()); f.put("hora_hasta", b.horaHasta().toString()); f.put("vigencia_desde", b.vigenciaDesde().toString()); if (b.vigenciaHasta() != null) f.put("vigencia_hasta_exclusiva", b.vigenciaHasta().toString()); filas.add(f); });
			case "excepciones" -> excepciones.listar(operador, actor.consultorioId(), periodo.desde(), periodo.hastaExclusivo(), profesional)
					.forEach(e -> { var f = new LinkedHashMap<String, Object>(); f.put("alcance", e.membershipId() == null ? "SEDE" : "PROFESIONAL"); if (e.membershipId() != null) f.put("profesional_id", e.membershipId()); f.put("tipo", e.tipo()); f.put("motivo", e.motivo()); f.put("desde", e.fechaDesde().toString()); f.put("hasta_exclusivo", e.fechaHasta().toString()); if (e.horaDesde() != null) { f.put("hora_desde", e.horaDesde().toString()); f.put("hora_hasta", e.horaHasta().toString()); } else f.put("horario", "DIA COMPLETO"); filas.add(f); });
			case "feriados" -> { var c = calendario.ver(operador, actor.consultorioId(), periodo.desde(), periodo.hastaExclusivo());
				c.feriados().forEach(d -> { var f = new LinkedHashMap<String, Object>(); f.put("fecha", d.fecha().toString()); f.put("dia", Periodo.dia(d.fecha())); f.put("feriado", d.nombre()); f.put("tipo", d.tipo()); f.put("cierra_por_feriado", c.cierraPorFeriado()); filas.add(f); }); }
		}
		List<String> avisos = new ArrayList<>();
		avisos.add("Período consultado: del " + periodo.desde() + " al " + periodo.hasta() + ".");
		if ("semanal".equals(tipo)) avisos.add("Los bloques semanales no incluyen el efecto de excepciones, feriados ni horario general de la sede.");
		if (filas.size() > 30) avisos.add("Hay " + filas.size() + " resultados; muestro los primeros 30.");
		String enlace = switch (tipo) {
			case "excepciones" -> "/horarios/excepciones";
			case "feriados" -> "/horarios/calendario/feriados";
			default -> "/horarios";
		};
		return new ResultadoDeHerramienta(filas.stream().limit(30).toList(), avisos, enlace, false);
	}
}
