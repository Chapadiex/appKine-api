package com.akine.resource.infrastructure;

import com.akine.assistant.spi.*;
import com.akine.organization.spi.PermissionEvaluator;
import com.akine.organization.spi.PermissionQuery;
import com.akine.resource.application.EspacioEstadoFiltro;
import com.akine.resource.application.EspacioService;
import com.akine.resource.application.OperatingActor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.*;

@Component
class EspaciosParaElAgente implements HerramientaDelAgente {
	private final EspacioService espacios;
	private final PermissionEvaluator permisos;

	EspaciosParaElAgente(EspacioService espacios, PermissionEvaluator permisos) {
		this.espacios = espacios;
		this.permisos = permisos;
	}

	@Override
	public boolean diferida() {
		return true;
	}

	public String nombre() { return "espacios"; }
	public String descripcion() {
		return "Lista los espacios de la sede. La ocupación por horario aún no está disponible; un box libre no garantiza un turno reservable.";
	}
	public String esquemaEntrada() {
		return "{\"type\":\"object\",\"additionalProperties\":false,\"required\":[\"tipo\"],\"properties\":{" +
				"\"tipo\":{\"type\":\"string\",\"enum\":[\"lista\",\"ocupacion\"]}," +
				"\"fecha\":{\"type\":\"string\"},\"espacio_id\":{\"type\":\"integer\",\"minimum\":1}}}";
	}
	public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String, Object> entrada, ContextoDeConsulta ctx) {
		if (actor.organizationId() == null || actor.consultorioId() == null) return ResultadoDeHerramienta.denegado();
		var decision = permisos.evaluate(new PermissionQuery(actor.accountId(), "espacio:read", actor.organizationId(),
				actor.consultorioId(), null, Instant.now()));
		if (!decision.granted() || decision.limitadaAActividadPropia() || "OWN".equals(decision.grantedByScope()))
			return ResultadoDeHerramienta.denegado();
		String tipo = EntradaDeHerramienta.texto(entrada, "tipo");
		if (tipo == null || !List.of("lista", "ocupacion").contains(tipo)) throw new IllegalArgumentException("tipo inválido");
		Long id = EntradaDeHerramienta.id(entrada, "espacio_id");
		if ("ocupacion".equals(tipo)) {
			var periodo = Periodo.resolver(entrada.get("fecha"), entrada.get("fecha"), ctx, Periodo.delDia(ctx.hoy()));
			return new ResultadoDeHerramienta(List.of(), List.of("Período consultado: del " + periodo.desde() + " al " + periodo.hasta() + ".",
					"La ocupación de boxes no está disponible para el asistente"), null, false);
		}
		var operador = new OperatingActor(actor.accountId(), actor.platformAdmin(), actor.organizationId(), actor.consultorioId(), actor.roleCode());
		var lista = espacios.list(operador, actor.organizationId(), actor.consultorioId(), EspacioEstadoFiltro.TODOS).stream()
				.filter(e -> e.deletedAt() == null && (id == null || e.id() == id)).toList();
		List<Map<String, Object>> filas = lista.stream().limit(30).map(e -> Map.<String, Object>of(
				"espacio_id", e.id(), "espacio", Objects.toString(e.name(), ""), "tipo", Objects.toString(e.tipo(), ""), "capacidad", e.capacidad(), "activo", "ACTIVO".equals(e.estado()))).toList();
		return new ResultadoDeHerramienta(filas, lista.size() > 30 ? List.of("Hay " + lista.size() + " resultados; muestro los primeros 30.") : List.of(), "/espacios", false);
	}
}
