package com.akine.contracting.infrastructure;

import com.akine.assistant.spi.*;
import com.akine.contracting.application.*;
import com.akine.contracting.spi.CoberturaCatalogoDirectory;
import com.akine.organization.spi.*;
import com.akine.platform.spi.listado.TextoDeBusqueda;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
class CatalogoParaElAgente implements HerramientaDelAgente {
 private final PermissionEvaluator permisos;
 private final FinanciadorService financiadores;
 private final CoberturaCatalogoDirectory cobertura;
 private final List<FuenteDeCatalogo> fuentes;
 CatalogoParaElAgente(PermissionEvaluator permisos, FinanciadorService financiadores,
   CoberturaCatalogoDirectory cobertura, List<FuenteDeCatalogo> fuentes) {
  this.permisos=permisos; this.financiadores=financiadores; this.cobertura=cobertura;
  this.fuentes=List.copyOf(fuentes);
 }
 /** La pregunta pide montos o topes: los da arancel_vigente, no el catálogo. */
 private static final java.util.regex.Pattern PIDE_MONTOS_O_TOPES = java.util.regex.Pattern.compile(
   "\\b(precio|precios|valor|valores|arancel|aranceles|coseguro|cuesta|cuestan|monto|tope|topes|por mes|limite mensual|sesiones mensuales"
   + "|cuanto (cobra|cobran|paga|pagan|abona|cubre|reconoce|sale|vale)|cuantas sesiones|que (nos )?reconoce|como se arma|como se calcula)\\b");
 private static String plegar(String texto) { return texto == null ? "" : TextoDeBusqueda.plegar(texto); }
 @Override
 public boolean diferida() {
     return true;
 }

 public String nombre() { return "catalogo"; }
 public String descripcion() { return "Consulta financiadores, planes, prácticas y productos. No consulta personas ni aranceles o cobertura de prácticas."; }
 public String esquemaEntrada() { return "{\"type\":\"object\",\"additionalProperties\":false,\"required\":[\"tipo\"],\"properties\":{" 
  + "\"tipo\":{\"type\":\"string\",\"enum\":[\"financiadores\",\"planes\",\"practicas\",\"productos\"]},"
  + "\"texto\":{\"type\":\"string\"},\"financiador_id\":{\"type\":\"integer\",\"minimum\":1}}}"; }
 public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String,Object> entrada, ContextoDeConsulta ctx) {
  String tipo=EntradaDeHerramienta.texto(entrada,"tipo");
  if (tipo == null || !Set.of("financiadores","planes","practicas","productos").contains(tipo)) throw new IllegalArgumentException("Tipo inválido");
  if (actor.organizationId()==null || actor.consultorioId()==null || (actor.platformAdmin() && "practicas".equals(tipo))) return ResultadoDeHerramienta.denegado();
  String permiso=switch(tipo) { case "practicas" -> "catalogo:read"; case "productos" -> "producto:read"; default -> "convenio:read"; };
  var decision=permisos.evaluate(new PermissionQuery(actor.accountId(), permiso, actor.organizationId(), actor.consultorioId(), null, Instant.now()));
  if (!decision.granted() || decision.limitadaAActividadPropia() || "OWN".equals(decision.grantedByScope()) || decision.viaSupportAccess()) return ResultadoDeHerramienta.denegado();
  String texto=EntradaDeHerramienta.texto(entrada,"texto");
  Long financiador=EntradaDeHerramienta.id(entrada,"financiador_id");
  List<Map<String,Object>> filas = switch(tipo) {
   case "financiadores" -> financiadores.buscar(new OperatingActor(actor.accountId(),actor.platformAdmin(),actor.organizationId(),actor.consultorioId()),
      new FinanciadorBusqueda(texto, EstadoFiltro.TODOS, null)).stream().map(f -> {
       Map<String,Object> m=new LinkedHashMap<>(); m.put("financiador_id",f.id()); m.put("nombre",f.nombre()); m.put("activo", "ACTIVO".equals(f.estado())); return m;
      }).toList();
   case "planes" -> cobertura.planes(actor.organizationId()).stream().filter(p -> financiador==null || p.financiadorId()==financiador)
      .filter(p -> coincide(texto,p.nombre()) || coincide(texto,p.financiadorNombre())).map(p -> {
       Map<String,Object> m=new LinkedHashMap<>(); m.put("financiador_id",p.financiadorId()); m.put("financiador",p.financiadorNombre());
       m.put("plan",p.nombre()); m.put("activo",p.operable()); return m;
      }).toList();
   default -> fuentes.stream().filter(f -> f.tipo().equals(tipo)).findFirst().orElseThrow().buscar(actor,texto,ctx);
  };
  List<String> avisos=new ArrayList<>();
  avisos.add("Catálogo actual consultado el " + ctx.hoy() + "; no representa su estado histórico.");
  // El catálogo no tiene precios: una pregunta de precio se redirige sea cual sea el tipo consultado.
  if (PIDE_MONTOS_O_TOPES.matcher(plegar(ctx.pregunta())).find()) avisos.add(ResultadoDeHerramienta.REDIRIGE + "arancel_vigente.");
  else if ("planes".equals(tipo) || "financiadores".equals(tipo))
   avisos.add("Para precio, coseguro, cobertura o tope mensual de sesiones de un plan, consultá arancel_vigente.");
  if (filas.size()>30) avisos.add("Hay " + filas.size() + " resultados; muestro los primeros 30.");
   // Practicas y productos se ven en otras pantallas, con otros permisos.
  String enlace="financiadores".equals(tipo) || "planes".equals(tipo) ? "/contratacion/financiadores" : null;
  return new ResultadoDeHerramienta(filas.subList(0,Math.min(30,filas.size())),avisos,enlace,false);
 }
 private static boolean coincide(String texto,String valor) {
  return texto==null || texto.isBlank() || (valor!=null && TextoDeBusqueda.plegar(valor).contains(TextoDeBusqueda.plegar(texto.strip())));
 }
}
