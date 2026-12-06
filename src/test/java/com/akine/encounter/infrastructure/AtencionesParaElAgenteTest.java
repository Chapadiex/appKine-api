package com.akine.encounter.infrastructure;

import com.akine.assistant.spi.*;
import com.akine.clinical.spi.*;
import com.akine.encounter.domain.port.AtencionesDePresencia;
import com.akine.offering.spi.OfertaDirectory;
import com.akine.organization.spi.*;
import com.akine.person.spi.PacienteDirectory;
import com.akine.platform.spi.identity.AccountIdentityDirectory;
import com.akine.platform.spi.audit.AuditoriaAparte;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AtencionesParaElAgenteTest {
 final PermissionEvaluator permisos=mock(PermissionEvaluator.class);
 final AtencionesDePresencia consulta=mock(AtencionesDePresencia.class);
 final HistoriaClinicaDirectory historias=mock(HistoriaClinicaDirectory.class);
 final PacienteDirectory pacientes=mock(PacienteDirectory.class);
 final OfertaDirectory ofertas=mock(OfertaDirectory.class);
 final ConsultorioMembershipDirectory miembros=mock(ConsultorioMembershipDirectory.class);
 final AccountIdentityDirectory cuentas=mock(AccountIdentityDirectory.class);
 final AtencionesParaElAgente herramienta=new AtencionesParaElAgente(permisos,consulta,historias,pacientes,ofertas,miembros,cuentas,mock(AuditoriaAparte.class));
 final ActorDelAsistente actor=new ActorDelAsistente(7,false,2L,3L,"PROFESIONAL");
 final ContextoDeConsulta ctx=new ContextoDeConsulta(LocalDate.of(2026,5,5),ZoneId.of("America/Argentina/Buenos_Aires"),null);

 @Test void deniegaAntesDeLeer() {
  when(permisos.evaluate(any())).thenReturn(PermissionDecision.rechazada(DenialKind.NO_CONTEXT));
  assertThat(herramienta.ejecutar(actor,Map.of(),ctx).sinPermiso()).isTrue();
  verifyNoInteractions(consulta,historias,pacientes,ofertas,miembros,cuentas,mock(AuditoriaAparte.class));
 }
 @Test void filtraPeriodoPersonaEstadoTurnoYAlcancePropio() {
  when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("ACTIVIDAD_PROPIA",false));
  when(historias.idsDePersona(2,42)).thenReturn(List.of(19L,20L));
  when(miembros.findTodasDeLaCuenta(2,7)).thenReturn(List.of(new ConsultorioMembershipSnapshot(11,7,2,3L,"PROFESIONAL","ACTIVA",Instant.EPOCH,null,true,true)));
  when(consulta.consultar(any())).thenReturn(new AtencionesDePresencia.Resultado(0,List.of()));
  var resultado=herramienta.ejecutar(actor,Map.of("persona_id",42,"desde","2026-05-03","hasta","2026-05-05","estado","cerrada","con_turno",false),ctx);
  var captor=ArgumentCaptor.forClass(AtencionesDePresencia.Filtro.class); verify(consulta).consultar(captor.capture());
  var f=captor.getValue(); assertThat(f.historias()).containsExactly(19L,20L); assertThat(f.profesionales()).containsExactly(11L);
  assertThat(f.desde()).isEqualTo(Instant.parse("2026-05-03T03:00:00Z")); assertThat(f.hasta()).isEqualTo(Instant.parse("2026-05-06T03:00:00Z"));
  assertThat(f.estado()).isEqualTo("CERRADA"); assertThat(f.conTurno()).isFalse(); assertThat(resultado.filas()).isEmpty();
  assertThat(resultado.advertencias()).contains("Período consultado: del 2026-05-03 al 2026-05-05.");
 }
 @Test void presentaSesionSinTurnoYAdvierteTruncamiento() {
  when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("CONSULTORIO",false));
  var fila=new AtencionesDePresencia.Fila(77,19,Instant.parse("2026-05-05T15:20:00Z"),"BORRADOR",4,8,false);
  when(consulta.consultar(any())).thenReturn(new AtencionesDePresencia.Resultado(31,List.of(fila)));
  when(historias.findPorId(2,19)).thenReturn(Optional.of(new HistoriaClinicaSnapshot(19,2,42,Instant.EPOCH,true,0)));
  var resultado=herramienta.ejecutar(actor,Map.of(),ctx);
  assertThat(resultado.filas()).singleElement().satisfies(f -> { assertThat(f).containsEntry("sesion_id",77L).containsEntry("persona_id",42L); assertThat(f.get("inicio")).isEqualTo("2026-05-05 12:20"); assertThat(f.get("dia")).isEqualTo("martes 05/05"); assertThat(f.get("con_turno")).isEqualTo(false); });
  assertThat(resultado.advertencias()).anyMatch(a -> a.contains("31 resultados"));
 }
 @Test void personaSinHistoriaAdvierteYNoConsultaSesiones() {
  when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("CONSULTORIO",false));
  when(historias.idsDePersona(2,88)).thenReturn(List.of());
  var resultado=herramienta.ejecutar(actor,Map.of("persona_id",88),ctx);
  assertThat(resultado.filas()).isEmpty();
  assertThat(resultado.advertencias()).containsExactly("No encontré esa persona");
  verifyNoInteractions(consulta);
 }

}
