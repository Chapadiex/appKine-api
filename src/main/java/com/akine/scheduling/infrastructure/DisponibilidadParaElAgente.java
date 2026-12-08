package com.akine.scheduling.infrastructure;

import com.akine.assistant.spi.*;
import com.akine.offering.spi.OfertaDirectory;
import com.akine.organization.spi.ConsultorioMembershipDirectory;
import com.akine.organization.spi.PermissionEvaluator;
import com.akine.organization.spi.PermissionQuery;
import com.akine.platform.spi.listado.TextoDeBusqueda;
import com.akine.scheduling.application.*;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Component
class DisponibilidadParaElAgente implements HerramientaDelAgente {
	private static final String ENLACE = "/agenda/disponibilidad";
	private final DisponibilidadDeTurnosService servicio;
	private final OfertaDirectory ofertas;
	private final PermissionEvaluator permisos;
	private final ConsultorioMembershipDirectory memberships;

	DisponibilidadParaElAgente(DisponibilidadDeTurnosService servicio, OfertaDirectory ofertas, PermissionEvaluator permisos, ConsultorioMembershipDirectory memberships) {
		this.servicio = servicio;
		this.ofertas = ofertas;
		this.permisos = permisos;
		this.memberships = memberships;
	}

	@Override
	public boolean diferida() {
		return true;
	}

	public String nombre() { return "disponibilidad"; }
	public String descripcion() {
		return "Busca huecos para reservar una oferta o sus profesionales elegibles. No reserva turnos. Para quién atiende una oferta usá tipo=profesionales; para huecos omití tipo.";
	}
	public String esquemaEntrada() {
		return "{\"type\":\"object\",\"additionalProperties\":false,\"properties\":{" +
				"\"tipo\":{\"type\":\"string\",\"enum\":[\"turnos\",\"profesionales\"]}," +
				"\"oferta\":{\"type\":\"string\"},\"oferta_id\":{\"type\":\"integer\"}," +
				"\"profesional\":{\"type\":\"string\"},\"profesional_id\":{\"type\":\"integer\"}," +
				"\"desde\":{\"type\":\"string\"},\"hasta\":{\"type\":\"string\"}}}";
	}

	public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String, Object> entrada, ContextoDeConsulta ctx) {
		if (actor.organizationId() == null || actor.consultorioId() == null) return ResultadoDeHerramienta.denegado();
		var decision = permisos.evaluate(new PermissionQuery(actor.accountId(), "turno:read", actor.organizationId(),
				actor.consultorioId(), null, Instant.now()));
		if (!decision.granted()) return ResultadoDeHerramienta.denegado();
		boolean propio = decision.limitadaAActividadPropia() || "OWN".equals(decision.grantedByScope());
		Long profesionalId = EntradaDeHerramienta.id(entrada, "profesional_id");
		if (propio) {
			var ids = memberships.findByAccount(actor.organizationId(), actor.accountId()).stream()
					.filter(m -> m.cubreConsultorio(actor.consultorioId()) && "PROFESIONAL".equals(m.roleCode()) && m.validAt(Instant.now()))
					.map(m -> m.membershipId()).toList();
			if (profesionalId != null && !ids.contains(profesionalId)) return ResultadoDeHerramienta.denegado();
			if (profesionalId == null) {
				if (ids.size() != 1) return ResultadoDeHerramienta.denegado();
				profesionalId = ids.getFirst();
			}
		}
		Long ofertaId = EntradaDeHerramienta.id(entrada, "oferta_id");
		String oferta = EntradaDeHerramienta.texto(entrada, "oferta");
		if (ofertaId == null && oferta != null) {
			var candidatas = ofertas.activasDeLaSede(actor.organizationId(), actor.consultorioId()).stream()
					.filter(o -> TextoDeBusqueda.plegar(o.nombreComercial()).contains(TextoDeBusqueda.plegar(oferta))).toList();
			if (candidatas.size() != 1) return aviso(candidatas.isEmpty() ? "No encontré esa oferta." : "Hay varias ofertas con ese nombre; indicá cuál.");
			ofertaId = candidatas.getFirst().id();
		}
		String tipo = EntradaDeHerramienta.texto(entrada, "tipo");
		if (tipo != null && !Set.of("turnos", "profesionales").contains(tipo)) throw new IllegalArgumentException("tipo inválido");
		var operador = new OperatingActor(actor.accountId(), actor.platformAdmin(), actor.organizationId(), actor.consultorioId(), actor.roleCode());
		String profesional = EntradaDeHerramienta.texto(entrada, "profesional");
		if ("profesionales".equals(tipo) || (profesional != null && (profesionalId == null || propio))) {
			Long filtroProfesional = profesionalId;
			var lista = servicio.profesionales(operador, actor.consultorioId(), ofertaId).stream()
					.filter(p -> filtroProfesional == null || p.id() == filtroProfesional)
					.filter(p -> profesional == null || TextoDeBusqueda.plegar(p.nombre()).contains(TextoDeBusqueda.plegar(profesional))).toList();
			if (propio && profesional != null && lista.isEmpty()) return ResultadoDeHerramienta.denegado();
			if ("profesionales".equals(tipo)) {
				List<Map<String, Object>> filas = lista.stream().limit(20).map(p -> Map.<String, Object>of("profesional_id", p.id(), "profesional", p.nombre())).toList();
				return new ResultadoDeHerramienta(filas, lista.size() > 20 ? List.of("Hay " + lista.size() + " resultados; muestro los primeros 20.") : List.of(), ENLACE, false);
			}
			if (lista.size() != 1) return aviso(lista.isEmpty() ? "No encontré ese profesional." : "Hay varios profesionales con ese nombre; indicá cuál.");
			profesionalId = lista.getFirst().id();
		}
		if (ofertaId == null) return aviso("Indicá la oferta para buscar turnos disponibles.");
		Periodo periodo = Periodo.resolver(entrada.get("desde"), entrada.get("hasta"), ctx, new Periodo(ctx.hoy(), ctx.hoy().plusDays(7)));
		var vista = servicio.buscar(operador, actor.consultorioId(), new BusquedaDeDisponibilidad(ofertaId, profesionalId,
				periodo.desde(), periodo.hastaExclusivo(), null, null, null, 200));
		List<String> avisos = new ArrayList<>();
		avisos.add("Período consultado: del " + periodo.desde() + " al " + periodo.hasta() + ".");
		int total = vista.horarios().size();
		if (total > 20 || vista.truncado()) avisos.add("Hay " + (vista.truncado() ? "al menos " : "") + total + " resultados; muestro los primeros 20.");
		avisos.addAll(vista.motivosSinHorario());
		List<Map<String, Object>> filas = vista.horarios().stream().limit(20).map(h -> {
			Map<String, Object> fila = new LinkedHashMap<>();
			fila.put("dia", Periodo.dia(h.desde().atZone(ctx.zona()).toLocalDate()));
			fila.put("inicio", Periodo.horaLocal(h.desde(), ctx.zona()));
			fila.put("hora", h.desde().atZone(ctx.zona()).format(DateTimeFormatter.ofPattern("HH:mm")));
			fila.put("profesional", h.profesionalNombre());
			fila.put("oferta", vista.ofertaNombre());
			if (h.espacioNombre() != null) fila.put("box", h.espacioNombre());
			return fila;
		}).toList();
		return new ResultadoDeHerramienta(filas, avisos, ENLACE, false);
	}
	private ResultadoDeHerramienta aviso(String texto) { return new ResultadoDeHerramienta(List.of(), List.of(texto), null, false); }
}
