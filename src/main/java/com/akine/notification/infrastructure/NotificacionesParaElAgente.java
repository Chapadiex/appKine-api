package com.akine.notification.infrastructure;

import com.akine.assistant.spi.*;
import com.akine.notification.application.*;
import com.akine.notification.domain.OutboxStatus;
import com.akine.organization.spi.*;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Component;
import java.time.Instant;
import java.util.*;

@Component
class NotificacionesParaElAgente implements HerramientaDelAgente {
	private final PermissionEvaluator permisos;
	private final ConsultaDeNotificacionesService notificaciones;
	NotificacionesParaElAgente(PermissionEvaluator permisos, ConsultaDeNotificacionesService notificaciones) { this.permisos = permisos; this.notificaciones = notificaciones; }
	@Override
	public boolean diferida() {
		return true;
	}

	public String nombre() { return "notificaciones"; }
	public String descripcion() { return "Lista envíos de la organización por fecha y estado; por defecto consulta hoy. No muestra contenido ni credenciales."; }
	public String esquemaEntrada() { return "{\"type\":\"object\",\"additionalProperties\":false,\"properties\":{\"desde\":{\"type\":\"string\"},\"hasta\":{\"type\":\"string\"},\"estado\":{\"type\":\"string\",\"enum\":[\"PENDIENTE\",\"PROCESANDO\",\"ENVIADA\",\"FALLIDA\",\"REINTENTABLE\",\"AGOTADA\"]}}}"; }
	public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String,Object> entrada, ContextoDeConsulta ctx) {
		if (actor.organizationId() == null) return ResultadoDeHerramienta.denegado();
		var decision = permisos.evaluate(new PermissionQuery(actor.accountId(), "colaborador:manage", actor.organizationId(), null, null, Instant.now()));
		if (!decision.granted() || decision.limitadaAActividadPropia() || "OWN".equals(decision.grantedByScope()) || "CONSULTORIO".equals(decision.grantedByScope())) return ResultadoDeHerramienta.denegado();
		Periodo periodo = Periodo.resolver(entrada.get("desde"), entrada.get("hasta"), ctx, Periodo.delDia(ctx.hoy()));
		String estado = EntradaDeHerramienta.texto(entrada, "estado");
		List<OutboxStatus> estados;
		try { estados = estado == null ? Arrays.asList(OutboxStatus.values()) : List.of(OutboxStatus.valueOf(estado.toUpperCase(Locale.ROOT))); }
		catch (IllegalArgumentException e) { throw new IllegalArgumentException("Estado inválido; valores permitidos: " + Arrays.toString(OutboxStatus.values())); }
		var operador = new OperatingActor(actor.accountId(), actor.platformAdmin(), actor.organizationId());
		List<Map<String,Object>> filas = new ArrayList<>();
		long total = 0;
		int pagina = 0;
		Page<ConsultaDeNotificacionesService.NotificacionResumen> resultados;
		// El listado viene del mas nuevo al mas viejo: al pasar el inicio del periodo no hay nada mas que ver.
		boolean anteriores = false;
		do {
			resultados = notificaciones.listar(operador, actor.organizationId(), estados, pagina++, 100);
			for (var n : resultados) {
				Instant fecha = n.creadaEn();
				if (fecha.isBefore(periodo.desdeInstante(ctx.zona()))) { anteriores = true; break; }
				if (!fecha.isBefore(periodo.hastaInstante(ctx.zona()))) continue;
				total++;
				if (filas.size() >= 30) continue;
				Map<String,Object> fila = new LinkedHashMap<>();
				fila.put("tipo", n.tipo().name()); fila.put("notificacion_id", n.id()); fila.put("fecha", Periodo.horaLocal(fecha, ctx.zona()));
				fila.put("dia", Periodo.dia(fecha.atZone(ctx.zona()).toLocalDate())); fila.put("canal", "EMAIL");
				fila.put("destinatario", n.destinatarioEnmascarado()); fila.put("estado", n.estado().name()); fila.put("error", n.ultimoError());
				filas.add(fila);
			}
		} while (!anteriores && resultados.hasNext() && pagina < 50);
		List<String> avisos = new ArrayList<>();
		avisos.add("Período consultado: del " + periodo.desde() + " al " + periodo.hasta() + ".");
		avisos.add("Las notificaciones corresponden a toda la organización; la fecha es la de creación.");
		if (total > 30) avisos.add("Hay " + total + " resultados; muestro los primeros 30.");
		if (!anteriores && resultados.hasNext()) avisos.add("Revisé solo las 5000 notificaciones más recientes.");
		return new ResultadoDeHerramienta(filas, avisos, null, false);
	}
}
