package com.akine.resource.infrastructure;

import com.akine.resource.application.*;
import com.akine.resource.domain.*;
import com.akine.assistant.spi.*;
import com.akine.assistant.spi.Periodo;
import java.time.ZoneId;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
class PracticasParaAsistenteAdapter implements FuenteDeCatalogo {
 private final CatalogoService servicio;
 PracticasParaAsistenteAdapter(CatalogoService servicio) { this.servicio = servicio; }
 public String tipo() { return "practicas"; }
 public List<Map<String,Object>> buscar(ActorDelAsistente actor, String texto, ContextoDeConsulta contexto) {
  ZoneId zona = contexto.zona();
  return servicio.buscar(new OperatingActor(actor.accountId(), actor.platformAdmin(), actor.organizationId(), actor.consultorioId()), CatalogoTipo.PRACTICA,
    new CatalogoBusqueda(texto, CatalogoEstadoFiltro.TODOS, null, null)).stream().map(p -> {
   Map<String,Object> f = new LinkedHashMap<>();
   f.put("codigo", p.codigo()); f.put("nombre", p.name()); f.put("activa", "ACTIVO".equals(p.estado()));
   f.put("vigencia_desde", p.validFrom() == null ? null : Periodo.horaLocal(p.validFrom(), zona));
   f.put("vigencia_hasta", p.validUntil() == null ? null : Periodo.horaLocal(p.validUntil(), zona));
   return f;
  }).toList();
 }
}
