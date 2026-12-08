package com.akine.contracting.infrastructure;

import com.akine.assistant.spi.*;
import com.akine.contracting.application.*;
import com.akine.contracting.spi.*;
import com.akine.organization.spi.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class CatalogoParaElAgenteTest {
 final PermissionEvaluator permisos=mock(PermissionEvaluator.class);
 final FinanciadorService financiadores=mock(FinanciadorService.class);
 final CoberturaCatalogoDirectory cobertura=mock(CoberturaCatalogoDirectory.class);
 final FuenteDeCatalogo practicas=mock(FuenteDeCatalogo.class);
 final FuenteDeCatalogo productos=mock(FuenteDeCatalogo.class);
 final CatalogoParaElAgente herramienta=new CatalogoParaElAgente(permisos,financiadores,cobertura,List.of(practicas,productos));
 final ActorDelAsistente actor=new ActorDelAsistente(1,false,2L,3L,"RECEPCION");
 final ContextoDeConsulta ctx=new ContextoDeConsulta(LocalDate.of(2026,12,5),ZoneId.of("America/Argentina/Buenos_Aires"),null);
 void conceder() { when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("CONSULTORIO",false)); }
 @Test void deniegaCadaTipoAntesDeLeer() {
  when(permisos.evaluate(any())).thenReturn(PermissionDecision.rechazada(DenialKind.NO_PERMISSION));
  for (String tipo:List.of("financiadores","planes","practicas","productos")) assertTrue(herramienta.ejecutar(actor,Map.of("tipo",tipo),ctx).sinPermiso());
  verifyNoInteractions(financiadores,cobertura,practicas,productos);
 }
 @Test void filtraPlanesPorFinanciadorYTextoSinCruzarOrganizacion() {
  conceder();
  when(cobertura.planes(2)).thenReturn(List.of(plan(7,"Mutual Álamo","Dorado"),plan(8,"Otro","Dorado"),plan(7,"Mutual Álamo","Básico")));
  var r=herramienta.ejecutar(actor,Map.of("tipo","planes","financiador_id",7,"texto","dor"),ctx);
  assertEquals(1,r.filas().size()); assertEquals("Dorado",r.filas().getFirst().get("plan"));
  verify(permisos).evaluate(argThat(q -> q.permissionCode().equals("convenio:read") && q.organizationId().equals(2L) && q.consultorioId().equals(3L)));
 }
 @Test void truncaYFiltraProductosYComunicaTotal() {
  conceder();
  when(practicas.tipo()).thenReturn("practicas"); when(productos.tipo()).thenReturn("productos");
  when(productos.buscar(actor,"pase",ctx)).thenReturn(java.util.stream.IntStream.range(0,35).mapToObj(i -> Map.<String,Object>of("nombre","Páse " + i)).toList());
  var r=herramienta.ejecutar(actor,Map.of("tipo","productos","texto","pase"),ctx);
  assertEquals(30,r.filas().size()); assertTrue(r.advertencias().stream().anyMatch(a -> a.contains("35")));
  verify(permisos).evaluate(argThat(q -> q.permissionCode().equals("producto:read")));
 }
 @Test void vacioYPracticasDeleganFiltro() {
  conceder(); when(practicas.tipo()).thenReturn("practicas"); when(practicas.buscar(actor,"movilidad",ctx)).thenReturn(List.of());
  var r=herramienta.ejecutar(actor,Map.of("tipo","practicas","texto","movilidad"),ctx);
  assertFalse(r.sinPermiso()); assertTrue(r.filas().isEmpty());
  verify(permisos).evaluate(argThat(q -> q.permissionCode().equals("catalogo:read")));
 }
 private static PlanCoberturaSnapshot plan(long financiador,String nombre,String plan) {
  return new PlanCoberturaSnapshot(1,2,financiador,nombre,true,"X",plan,LocalDate.of(2025,1,1),null,false,false,null,null,true);
 }
 @Test void unaPreguntaDePrecioSobrePracticasRedirigeAlArancel() {
  conceder(); when(practicas.tipo()).thenReturn("practicas"); when(practicas.buscar(eq(actor),isNull(),any())).thenReturn(List.of(Map.of("nombre","TENS")));
  var precio=herramienta.ejecutar(actor,Map.of("tipo","practicas"),ctx.conPregunta("¿Cuánto sale una sesión?"));
  assertTrue(precio.advertencias().contains(ResultadoDeHerramienta.REDIRIGE + "arancel_vigente."));
  var valor=herramienta.ejecutar(actor,Map.of("tipo","practicas"),ctx.conPregunta("como esta cargado el valor de kinesio para obra social del sur"));
  assertTrue(valor.advertencias().contains(ResultadoDeHerramienta.REDIRIGE + "arancel_vigente."));
  var lista=herramienta.ejecutar(actor,Map.of("tipo","practicas"),ctx.conPregunta("¿Qué prácticas tenemos?"));
  assertTrue(lista.advertencias().stream().noneMatch(a -> a.startsWith(ResultadoDeHerramienta.REDIRIGE)));
 }
 @Test void elFinanciadorSigueViajandoComoNombre() {
  conceder();
  var f=mock(FinanciadorView.class); when(f.nombre()).thenReturn("Mutual Uno"); when(f.estado()).thenReturn("ACTIVO");
  when(financiadores.buscar(any(),any())).thenReturn(List.of(f));
  assertEquals("Mutual Uno",herramienta.ejecutar(actor,Map.of("tipo","financiadores"),ctx).filas().getFirst().get("nombre"));
 }
}
