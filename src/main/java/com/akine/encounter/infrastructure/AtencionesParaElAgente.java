package com.akine.encounter.infrastructure;

import com.akine.assistant.spi.*;
import com.akine.clinical.spi.HistoriaClinicaDirectory;
import com.akine.encounter.domain.port.AtencionesDePresencia;
import com.akine.offering.spi.OfertaDirectory;
import com.akine.organization.spi.*;
import com.akine.person.spi.PacienteDirectory;
import com.akine.platform.spi.identity.AccountIdentityDirectory;
import com.akine.platform.spi.audit.AuditoriaAparte;
import com.akine.platform.spi.audit.AuditEntry;
import org.slf4j.MDC;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
class AtencionesParaElAgente implements HerramientaDelAgente {
 private final AuditoriaAparte auditoria;
 private final PermissionEvaluator permisos;
 private final AtencionesDePresencia atenciones;
 private final HistoriaClinicaDirectory historias;
 private final PacienteDirectory pacientes;
 private final OfertaDirectory ofertas;
 private final ConsultorioMembershipDirectory memberships;
 private final AccountIdentityDirectory identidades;
 AtencionesParaElAgente(PermissionEvaluator permisos, AtencionesDePresencia atenciones,
   HistoriaClinicaDirectory historias, PacienteDirectory pacientes, OfertaDirectory ofertas,
   ConsultorioMembershipDirectory memberships, AccountIdentityDirectory identidades, AuditoriaAparte auditoria) {
  this.auditoria=auditoria;
  this.permisos=permisos; this.atenciones=atenciones; this.historias=historias; this.pacientes=pacientes;
  this.ofertas=ofertas; this.memberships=memberships; this.identidades=identidades;
 }
 public String nombre() { return "atenciones"; }
 public String descripcion() { return "Lista sesiones iniciadas en la sede, con o sin turno, para saber quién fue atendido. No muestra prácticas ni datos clínicos."; }
 public String esquemaEntrada() { return "{\"type\":\"object\",\"additionalProperties\":false,\"properties\":{" 
   + "\"persona_id\":{\"type\":\"integer\",\"description\":\"ID de persona obtenido de otra herramienta\"},\"desde\":{\"type\":\"string\",\"description\":\"Primer día del período\"},\"hasta\":{\"type\":\"string\",\"description\":\"Último día del período inclusive\"},"
   + "\"estado\":{\"type\":\"string\",\"enum\":[\"BORRADOR\",\"CERRADA\"],\"description\":\"Estado de la sesión\"},\"con_turno\":{\"type\":\"boolean\",\"description\":\"Filtra sesiones con o sin turno\"}}}"; }
 @Transactional(readOnly=true)
 public ResultadoDeHerramienta ejecutar(ActorDelAsistente actor, Map<String,Object> entrada, ContextoDeConsulta ctx) {
  if (actor.organizationId()==null || actor.consultorioId()==null) return ResultadoDeHerramienta.denegado();
  Instant ahora=Instant.now();
  var decision=permisos.evaluate(new PermissionQuery(actor.accountId(),"turno:read",actor.organizationId(),actor.consultorioId(),null,ahora));
  if (!decision.granted()) return ResultadoDeHerramienta.denegado();
  if (decision.viaSupportAccess()) auditoria.registrarAccesoDeSoporte(new AuditEntry(
    actor.organizationId(),actor.consultorioId(),actor.accountId(),"SUPPORT_ACCESS_USED","ATENCIONES",null,null,null,
    Map.of("permiso","turno:read"),null,MDC.get("traceId"),ahora));
  Long persona=EntradaDeHerramienta.id(entrada,"persona_id");
  var periodo=Periodo.resolver(entrada.get("desde"), entrada.get("desde") != null && entrada.get("hasta") == null
    ? ctx.hoy().toString() : entrada.get("hasta"),ctx,Periodo.delDia(ctx.hoy()));
  String estado=EntradaDeHerramienta.texto(entrada,"estado");
  if (estado != null) { estado=estado.toUpperCase(Locale.ROOT); if (!Set.of("BORRADOR","CERRADA").contains(estado)) throw new IllegalArgumentException("Estado inválido"); }
  Object conTurno=entrada.get("con_turno");
  if (conTurno != null && !(conTurno instanceof Boolean)) throw new IllegalArgumentException("con_turno debe ser booleano");
  long org=actor.organizationId(), sede=actor.consultorioId();
  List<Long> propias=decision.limitadaAActividadPropia() ? memberships.findTodasDeLaCuenta(org,actor.accountId()).stream()
    .filter(m -> m.cubreConsultorio(sede)).map(ConsultorioMembershipSnapshot::membershipId).toList() : null;
  var ids=persona == null ? null : historias.idsDePersona(org,persona);
  if (persona != null && ids.isEmpty()) return new ResultadoDeHerramienta(List.of(),List.of("No encontré esa persona"),"/agenda/recepcion",false);
  var resultado=atenciones.consultar(new AtencionesDePresencia.Filtro(org,sede,periodo.desdeInstante(ctx.zona()),
    periodo.hastaInstante(ctx.zona()),ids,propias,estado,(Boolean)conTurno));
  var filas=resultado.filas();
  var porOferta=ofertas.findTodas(org,sede,filas.stream().map(AtencionesDePresencia.Fila::oferta).toList());
  var porMiembro=memberships.findTodas(org,filas.stream().map(AtencionesDePresencia.Fila::profesional).toList());
  var cuentas=identidades.identidadesDe(porMiembro.values().stream().map(ConsultorioMembershipSnapshot::accountId).toList());
  List<Map<String,Object>> salida=new ArrayList<>();
  for (var f:filas) {
   var hc=historias.findPorId(org,f.historia());
   var paciente=hc.flatMap(h -> pacientes.find(org,h.personaId()));
   var miembro=porMiembro.get(f.profesional());
   var cuenta=miembro == null ? null : cuentas.get(miembro.accountId());
   var oferta=porOferta.get(f.oferta());
   Map<String,Object> fila=new LinkedHashMap<>();
   fila.put("sesion_id",f.sesion()); fila.put("persona_id",hc.map(h -> h.personaId()).orElse(null));
   fila.put("persona",paciente.map(p -> p.nombreCompleto()).orElse(null));
   fila.put("inicio",Periodo.horaLocal(f.inicio(),ctx.zona()));
   fila.put("dia",Periodo.dia(f.inicio().atZone(ctx.zona()).toLocalDate()));
   fila.put("hora",f.inicio().atZone(ctx.zona()).format(DateTimeFormatter.ofPattern("HH:mm")));
   fila.put("estado",f.estado()); fila.put("servicio",oferta == null ? null : oferta.nombreComercial());
   fila.put("profesional",cuenta == null ? null : cuenta.nombreCompleto()); fila.put("con_turno",f.conTurno());
   salida.add(fila);
  }
  List<String> avisos=new ArrayList<>();
  avisos.add("Período consultado: del "+periodo.desde()+" al "+periodo.hasta()+".");
  if (decision.limitadaAActividadPropia()) avisos.add("Solo se incluyen las atenciones de tu actividad propia.");
  if (resultado.total()>30) avisos.add("Hay "+resultado.total()+" resultados; muestro los primeros 30.");
  // Para el modelo (no se muestra): la atención no trae qué se le hizo; eso lo da otra herramienta.
  if (!salida.isEmpty()) avisos.add("Estas filas no incluyen qué prácticas o tratamientos se aplicaron: para eso consultá practicas_aplicadas.");
  return new ResultadoDeHerramienta(salida,avisos,"/agenda/recepcion",false);
 }
}
