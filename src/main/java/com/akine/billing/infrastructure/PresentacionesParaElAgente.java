package com.akine.billing.infrastructure;

import com.akine.assistant.spi.*;
import com.akine.billing.application.*;
import com.akine.organization.spi.PermissionEvaluator;
import com.akine.organization.spi.PermissionQuery;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.*;

@Component
class PresentacionesParaElAgente implements HerramientaDelAgente {
 private final PermissionEvaluator permisos;
 private final PresentacionService presentaciones;
 private final LiquidacionService liquidaciones;
 PresentacionesParaElAgente(PermissionEvaluator permisos, PresentacionService presentaciones, LiquidacionService liquidaciones) {
  this.permisos = permisos; this.presentaciones = presentaciones; this.liquidaciones = liquidaciones;
 }
 @Override
 public boolean diferida() {
     return true;
 }

 public String nombre() { return "presentaciones"; }
 public String descripcion() { return "Consulta lotes de la sede y estado de cuenta de un financiador de toda la organización, incluyendo antigüedad y prestaciones sin presentar."; }
 public String esquemaEntrada() { return """
  {"type":"object","additionalProperties":false,"required":["tipo"],"properties":{
  "tipo":{"enum":["lotes","estado_cuenta"]},"financiador_id":{"type":"integer","description":"Obligatorio para estado_cuenta"},
  "desde":{"type":"string","description":"Inicio del período de los lotes"},"hasta":{"type":"string","description":"Fin del período de los lotes"}}}
  """; }
 public boolean disponiblePara(ActorDelAsistente actor) {
  if (actor.organizationId() == null || actor.consultorioId() == null) return false;
  var d = permisos.evaluate(new PermissionQuery(actor.accountId(), "cobro:register", actor.organizationId(), actor.consultorioId(), null, Instant.now()));
  return d.granted() && !"OWN".equals(d.grantedByScope()) && !d.limitadaAActividadPropia();
 }
 public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String, Object> entrada, ContextoDeConsulta ctx) {
  if (!disponiblePara(actor)) return ResultadoDeHerramienta.denegado();
  String tipo = EntradaDeHerramienta.texto(entrada, "tipo");
  if (!List.of("lotes", "estado_cuenta").contains(tipo)) throw new IllegalArgumentException("Tipo inválido");
  Long financiador = EntradaDeHerramienta.id(entrada, "financiador_id");
  OperatingActor op = new OperatingActor(actor.accountId(), actor.platformAdmin(), actor.organizationId(), actor.consultorioId());
  List<Map<String, Object>> filas = new ArrayList<>();
  List<String> avisos = new ArrayList<>();
  Map<String, Object> resumen = new LinkedHashMap<>();
  if (tipo.equals("estado_cuenta")) {
   if (financiador == null) throw new IllegalArgumentException("Falta financiador_id");
   if (entrada.get("desde") != null || entrada.get("hasta") != null) throw new IllegalArgumentException("El estado de cuenta no admite período");
   var c = liquidaciones.estadoDeCuenta(op, actor.consultorioId(), financiador);
   // Cifras de toda la consulta: van al resumen. El financiador queda en los tramos, que son el detalle.
   resumen.put("presentado", c.totalPresentado()); resumen.put("debitado", c.totalDebitado()); resumen.put("retenido", c.totalRetenido());
   resumen.put("cobrado", c.totalCobrado()); resumen.put("saldo", c.saldo()); resumen.put("sin_presentar", c.sinPresentar());
   resumen.put("prestaciones_sin_presentar", c.prestacionesSinPresentar());
   for (var t : c.antiguedad()) filas.add(Map.of("tipo", "ANTIGUEDAD", "financiador_id", c.financiadorId(), "financiador", c.financiadorNombre(), "tramo", t.tramo(), "saldo", t.saldo(), "liquidaciones", t.liquidaciones()));
   avisos.add("El estado de cuenta comprende toda la organización, al " + ctx.hoy() + ".");
   // El servicio suma los lotes y las prestaciones de todas las monedas y no informa cual: no se puede declarar.
   avisos.add("El estado de cuenta no distingue moneda: si el financiador opera en más de una, las cifras las suman juntas.");
  } else {
   Periodo p = Periodo.resolver(entrada.get("desde"), entrada.get("hasta"), ctx, null);
   if (p != null) avisos.add("Período consultado: del " + p.desde() + " al " + p.hasta() + ".");
   var lotes = presentaciones.buscar(op, actor.consultorioId(), null, financiador, p == null ? null : p.desde(), p == null ? null : p.hasta(), 31, 0);
   for (var l : lotes.subList(0, Math.min(30, lotes.size()))) {
    Map<String, Object> f = new LinkedHashMap<>();
    f.put("presentacion_id", l.id()); f.put("financiador_id", l.financiadorId()); f.put("financiador", l.financiadorNombre());
    if (l.numero() != null) f.put("numero", l.numero());
    f.put("desde", l.periodoDesde().toString()); f.put("hasta", l.periodoHasta().toString()); f.put("estado", l.estado().name());
    f.put("moneda", l.moneda()); f.put("presentado", l.totalPresentado()); f.put("debitado", l.totalDebitado());
    f.put("retenido", l.totalRetenido()); f.put("cobrado", l.totalCobrado()); f.put("saldo", l.saldo()); filas.add(f);
   }
   if (lotes.size() > 30) avisos.add("Hay más de 30 lotes; muestro los primeros 30.");
  }
  return new ResultadoDeHerramienta(filas, avisos, "/presentaciones", false, resumen);
 }
}
