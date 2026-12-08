package com.akine.portal.infrastructure;

import com.akine.assistant.spi.*;
import com.akine.organization.spi.*;
import com.akine.portal.application.*;
import com.akine.portal.domain.exception.PortalNoEncontradoException;
import org.springframework.stereotype.Component;
import java.time.Instant;
import java.util.*;

@Component
class PortalParaElAgente implements HerramientaDelAgente {
	private final PermissionEvaluator permisos;
	private final AccesoAlPortalService acceso;
	PortalParaElAgente(PermissionEvaluator permisos, AccesoAlPortalService acceso) { this.permisos = permisos; this.acceso = acceso; }
	@Override
	public boolean diferida() {
		return true;
	}

	public String nombre() { return "portal"; }
	public String descripcion() { return "Consulta el estado de acceso al portal de una persona por persona_id. No consulta turnos ni muestra credenciales."; }
	public String esquemaEntrada() { return "{\"type\":\"object\",\"additionalProperties\":false,\"properties\":{\"persona_id\":{\"type\":\"integer\"}},\"required\":[\"persona_id\"]}"; }
	public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String,Object> entrada, ContextoDeConsulta ctx) {
		if (actor.organizationId() == null || actor.consultorioId() == null) return ResultadoDeHerramienta.denegado();
		var decision = permisos.evaluate(new PermissionQuery(actor.accountId(), "paciente:read", actor.organizationId(), actor.consultorioId(), null, Instant.now()));
		if (!decision.granted() || decision.limitadaAActividadPropia() || "OWN".equals(decision.grantedByScope())) return ResultadoDeHerramienta.denegado();
		Long id = EntradaDeHerramienta.id(entrada, "persona_id");
		if (id == null) throw new IllegalArgumentException("Falta 'persona_id'");
		AccesoAlPortalView vista;
		try { vista = acceso.estado(new OperatingActor(actor.accountId(), actor.platformAdmin(), actor.organizationId(), actor.consultorioId(), actor.roleCode()), id); }
		catch (PortalNoEncontradoException e) { return new ResultadoDeHerramienta(List.of(), List.of("No encontré esa persona"), null, false); }
		Instant fecha = switch (vista.estado()) { case INVITADO -> vista.invitadoEn(); case ACTIVO -> vista.activoDesde(); case REVOCADO -> vista.revocadoEn(); default -> null; };
		Map<String,Object> fila = new LinkedHashMap<>();
		fila.put("persona_id", id); fila.put("estado", vista.estado().name());
		fila.put("fecha", fecha == null ? null : Periodo.horaLocal(fecha, ctx.zona()));
		if (fecha != null) fila.put("dia", Periodo.dia(fecha.atZone(ctx.zona()).toLocalDate()));
		// La configuracion del portal exige tenant:update; sin el, la ficha de la persona muestra su acceso.
		boolean configura = permisos.evaluate(new PermissionQuery(actor.accountId(), "tenant:update", actor.organizationId(),
				actor.consultorioId(), null, Instant.now())).granted();
		return new ResultadoDeHerramienta(List.of(fila), List.of(), configura ? "/organizacion/portal" : "/pacientes/" + id, false);
	}
}
