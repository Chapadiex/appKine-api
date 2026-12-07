package com.akine.scheduling.infrastructure;

import com.akine.assistant.spi.*;
import com.akine.organization.spi.*;
import com.akine.scheduling.application.*;
import com.akine.scheduling.domain.*;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class EsperaYSeriesParaElAgenteTest {
    final ListaDeEsperaService espera = mock(ListaDeEsperaService.class);
    final SerieDeTurnosService series = mock(SerieDeTurnosService.class);
    final PermissionEvaluator permisos = mock(PermissionEvaluator.class);
    final EsperaYSeriesParaElAgente herramienta = new EsperaYSeriesParaElAgente(espera, series, permisos);
    final ActorDelAsistente actor = new ActorDelAsistente(8, false, 11L, 12L, "ORG_ADMIN");
    final ContextoDeConsulta ctx = new ContextoDeConsulta(LocalDate.of(2030, 1, 2), ZoneId.of("UTC"), null);
    void habilitar() { when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("CONSULTORIO", false)); }
    EntradaDeEsperaView entrada(long id, String prioridad) {
        return new EntradaDeEsperaView(id, 22, "Paciente sintético", "x", null, 33, "Servicio sintético", null, null, null, null, null, null, List.of(), null, null, prioridad, null, "ACTIVA", null, null, Instant.EPOCH, 1);
    }
    @Test void deniegaAlcancePropioSinConsultar() {
        when(permisos.evaluate(any())).thenReturn(PermissionDecision.concedida("OWN", false));
        assertTrue(herramienta.ejecutar(actor, Map.of("tipo", "lista_espera"), ctx).sinPermiso());
        verifyNoInteractions(espera, series);
    }
    @Test void filtraPrioridadAntesDeRecortarYPasaPersonaYOferta() {
        habilitar();
        var entradas = new ArrayList<EntradaDeEsperaView>();
        for (int i = 0; i < 35; i++) entradas.add(entrada(i + 1, "URGENTE"));
        entradas.add(entrada(40, "NORMAL"));
        when(espera.listar(any(), eq(12L), eq(EstadoListaDeEspera.ACTIVA), eq(33L), eq(22L), eq(0), eq(100)))
                .thenReturn(new EntradasDeEsperaPagina(entradas, 36));
        var resultado = herramienta.ejecutar(actor, Map.of("tipo", "lista_espera", "persona_id", 22, "oferta_id", 33, "prioridad", "URGENTE"), ctx);
        assertEquals(30, resultado.filas().size());
        assertTrue(resultado.advertencias().getFirst().contains("35"));
        assertEquals("URGENTE", resultado.filas().getFirst().get("prioridad"));
    }
    @Test void coincidenciasUsaHorarioLocalYFiltraPersona() {
        habilitar();
        when(espera.coincidencias(any(), eq(12L), isNull(), eq(33L), any(), isNull())).thenReturn(List.of(entrada(1, "ALTA")));
        var resultado = herramienta.ejecutar(actor, Map.of("tipo", "coincidencias", "oferta_id", 33, "inicio", "2030-01-02T10:00", "persona_id", 22), ctx);
        assertEquals(1, resultado.filas().size());
        verify(espera).coincidencias(any(), eq(12L), isNull(), eq(33L), eq(Instant.parse("2030-01-02T10:00:00Z")), isNull());
    }
    @Test void seriesTransmiteEstadoYPersona() {
        habilitar();
        when(series.listar(any(), eq(12L), eq(22L), eq(EstadoDeSerie.CANCELADA), eq(0), eq(30))).thenReturn(new SeriePagina(List.of(), 0));
        assertTrue(herramienta.ejecutar(actor, Map.of("tipo", "series", "persona_id", 22, "estado", "CANCELADA"), ctx).filas().isEmpty());
        verify(series).listar(any(), eq(12L), eq(22L), eq(EstadoDeSerie.CANCELADA), eq(0), eq(30));
    }
}
