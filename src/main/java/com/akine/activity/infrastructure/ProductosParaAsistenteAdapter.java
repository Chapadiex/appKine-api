package com.akine.activity.infrastructure;

import com.akine.activity.application.OperatingActor;
import com.akine.activity.application.ProductoService;
import com.akine.assistant.spi.*;
import com.akine.platform.spi.listado.TextoDeBusqueda;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
class ProductosParaAsistenteAdapter implements FuenteDeCatalogo {
 private final ProductoService servicio;
 ProductosParaAsistenteAdapter(ProductoService servicio) { this.servicio = servicio; }
 public String tipo() { return "productos"; }
 public List<Map<String,Object>> buscar(ActorDelAsistente actor, String texto, ContextoDeConsulta contexto) {
  return servicio.listar(new OperatingActor(actor.accountId(), actor.platformAdmin(), actor.organizationId(), actor.consultorioId()), actor.consultorioId(), true).stream()
   .filter(p -> TextoDeBusqueda.contiene(p.nombre(), texto)).map(p -> {
   Map<String,Object> f = new LinkedHashMap<>();
   f.put("nombre", p.nombre()); f.put("precio", p.precio()); f.put("moneda", p.moneda());
   f.put("creditos", p.creditos()); f.put("vigencia_dias", p.vigenciaDias());
   f.put("vigencia_desde", p.vigenciaDesde() == null ? null : p.vigenciaDesde().toString()); f.put("vigencia_hasta", p.vigenciaHasta() == null ? null : p.vigenciaHasta().toString()); f.put("activo", p.active());
   return f;
  }).toList();
 }
}
