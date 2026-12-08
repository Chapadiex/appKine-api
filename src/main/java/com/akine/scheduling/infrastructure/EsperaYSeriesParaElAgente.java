package com.akine.scheduling.infrastructure;

import com.akine.assistant.spi.*;
import com.akine.organization.spi.*;
import com.akine.scheduling.application.*;
import com.akine.scheduling.domain.*;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.*;

/** Lectura de espera y recurrencias en la sede activa. */
@Component
class EsperaYSeriesParaElAgente implements HerramientaDelAgente {
    private static final int TOPE = 30;
    private final ListaDeEsperaService espera;
    private final SerieDeTurnosService series;
    private final PermissionEvaluator permisos;

    EsperaYSeriesParaElAgente(ListaDeEsperaService espera, SerieDeTurnosService series, PermissionEvaluator permisos) {
        this.espera = espera; this.series = series; this.permisos = permisos;
    }
    @Override
    public boolean diferida() {
        return true;
    }

    public String nombre() { return "agenda_espera_y_series"; }
    public String descripcion() { return "Consulta lista de espera activa, coincidencias para un hueco o series de turnos y sus próximas fechas. Para series indicá persona_id."; }
    public String esquemaEntrada() {
        return """
                {"type":"object","additionalProperties":false,"properties":{
                "tipo":{"type":"string","enum":["lista_espera","coincidencias","series"]},
                "persona_id":{"type":"integer"},"oferta_id":{"type":"integer"},
                "prioridad":{"type":"string","enum":["NORMAL","ALTA","URGENTE"]},
                "estado":{"type":"string","enum":["VIGENTE","CANCELADA","FINALIZADA"]},
                "turno_id":{"type":"integer"},"profesional_id":{"type":"integer"},
                "inicio":{"type":"string","description":"Fecha y hora local del hueco, YYYY-MM-DDTHH:mm"}},"required":["tipo"]}
                """;
    }
    public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String, Object> entrada, ContextoDeConsulta ctx) {
        if (actor.organizationId() == null || actor.consultorioId() == null) return ResultadoDeHerramienta.denegado();
        var decision = permisos.evaluate(new PermissionQuery(actor.accountId(), "turno:read", actor.organizationId(), actor.consultorioId(), null, Instant.now()));
        if (!decision.granted() || decision.limitadaAActividadPropia() || "OWN".equals(decision.grantedByScope())) return ResultadoDeHerramienta.denegado();
        var operador = new OperatingActor(actor.accountId(), actor.platformAdmin(), actor.organizationId(), actor.consultorioId(), actor.roleCode());
        String tipo = EntradaDeHerramienta.texto(entrada, "tipo");
        Long persona = EntradaDeHerramienta.id(entrada, "persona_id");
        Long oferta = EntradaDeHerramienta.id(entrada, "oferta_id");
        List<Map<String, Object>> filas = new ArrayList<>();
        List<String> avisos = new ArrayList<>();
        if ("series".equals(tipo)) {
            if (persona == null) throw new IllegalArgumentException("Para consultar series indicá persona_id");
            String estado = EntradaDeHerramienta.texto(entrada, "estado");
            var pagina = series.listar(operador, actor.consultorioId(), persona, estado == null ? null : EstadoDeSerie.valueOf(estado), 0, TOPE);
            for (var s : pagina.contenido()) {
                Map<String, Object> f = new LinkedHashMap<>();
                f.put("serie_id", s.id()); f.put("persona_id", s.personaId()); f.put("persona", s.personaNombre());
                f.put("oferta_id", s.ofertaId()); f.put("oferta", s.ofertaNombre()); f.put("estado", s.estado().name());
                f.put("frecuencia", s.frecuencia()); f.put("dias_semana", s.diasSemana()); f.put("hora", s.hora().toString());
                f.put("desde", s.fechaDesde().toString()); f.put("hasta", s.fechaHasta() == null ? null : s.fechaHasta().toString());
                f.put("pendientes", s.turnosPendientes());
                var futuros = series.ver(operador, actor.consultorioId(), s.id()).turnos().stream()
                        .filter(t -> t.inicio().isAfter(Instant.now()) && Set.of("RESERVADO", "CONFIRMADO").contains(t.estado()))
                        .sorted(Comparator.comparing(TurnoView::inicio)).toList();
                f.put("proximas_fechas", futuros.stream().limit(TOPE).map(t -> Periodo.horaLocal(t.inicio(), ctx.zona())).toList());
                if (futuros.size() > TOPE) avisos.add("Serie " + s.id() + ": muestro las primeras " + TOPE + " fechas pendientes.");
                filas.add(f);
            }
            if (pagina.total() > TOPE) avisos.add("Hay " + pagina.total() + " series; muestro las primeras " + TOPE + ".");
        } else if ("lista_espera".equals(tipo) || "coincidencias".equals(tipo)) {
            String prioridad = EntradaDeHerramienta.texto(entrada, "prioridad");
            if (prioridad != null) PrioridadListaDeEspera.valueOf(prioridad);
            List<EntradaDeEsperaView> entradas = new ArrayList<>();
            if ("coincidencias".equals(tipo)) {
                String inicio = EntradaDeHerramienta.texto(entrada, "inicio");
                Instant instante = inicio == null ? null : LocalDateTime.parse(inicio).atZone(ctx.zona()).toInstant();
                entradas.addAll(espera.coincidencias(operador, actor.consultorioId(), EntradaDeHerramienta.id(entrada, "turno_id"), oferta, instante, EntradaDeHerramienta.id(entrada, "profesional_id")));
            } else {
                int pagina = 0; long total;
                do {
                    var lote = espera.listar(operador, actor.consultorioId(), EstadoListaDeEspera.ACTIVA, oferta, persona, pagina++, 100);
                    entradas.addAll(lote.entradas()); total = lote.total();
                    if (lote.entradas().isEmpty()) break;
                } while ((long) entradas.size() < total);
            }
            var seleccion = entradas.stream().filter(e -> (persona == null || e.personaId() == persona) && (oferta == null || e.ofertaId() == oferta) && (prioridad == null || prioridad.equals(e.prioridad()))).toList();
            for (var e : seleccion.stream().limit(TOPE).toList()) {
                Map<String, Object> f = new LinkedHashMap<>();
                f.put("espera_id", e.id()); f.put("persona_id", e.personaId()); f.put("persona", e.personaNombre());
                f.put("oferta_id", e.ofertaId()); f.put("oferta", e.ofertaNombre()); f.put("prioridad", e.prioridad());
                f.put("profesional", e.profesionalNombre()); f.put("desde", e.fechaDesde()); f.put("hasta", e.fechaHasta());
                f.put("dias", e.dias()); f.put("hora_desde", e.horaDesde()); f.put("hora_hasta", e.horaHasta()); filas.add(f);
            }
            if (seleccion.size() > TOPE) avisos.add("Hay " + seleccion.size() + " personas en espera; muestro las primeras " + TOPE + ".");
        } else throw new IllegalArgumentException("tipo no válido");
        return new ResultadoDeHerramienta(filas, avisos, "/agenda", false);
    }
}
