package com.akine.offering.infrastructure;

import com.akine.assistant.application.PeriodoDeLaPregunta;
import com.akine.assistant.spi.*;
import com.akine.offering.spi.*;
import com.akine.organization.spi.*;
import com.akine.resource.spi.*;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class OfertasEnElAsistenteTest {
    @Test
    void encuentra_practicas_por_nombre_y_codigo_en_ofertas_de_la_sede() {
        var ofertas = mock(OfertaDirectory.class);
        var practicas = mock(PracticasDeOfertaDirectory.class);
        var catalogo = mock(CatalogoDirectory.class);
        var evaluador = mock(PermissionEvaluator.class);
        when(evaluador.evaluate(any())).thenReturn(PermissionDecision.concedida("CONSULTORIO", false));
        var hoy = LocalDate.of(2026, 3, 1);
        var ctx = new ContextoDeConsulta(hoy, ZoneId.of("UTC"), null);
        var actor = new ActorDelAsistente(1L, false, 2L, 3L, "ADMINISTRATIVO");
        when(ofertas.activasDeLaSede(2, 3)).thenReturn(List.of(new OfertaSnapshot(4, 2, 3, 1L,
                "Movimiento", 45, 1, false, true, false, false, true, hoy, null, true)));
        when(practicas.practicasHabilitadas(2, 3, 4)).thenReturn(List.of(new PracticaDeOferta(5, true)));
        when(catalogo.practicasVigentes(2L, hoy.atStartOfDay(ctx.zona()).toInstant())).thenReturn(List.of(
                new CatalogoSnapshot(5, 2L, "ABC7", "Terapia térmica", null, null, true, true, null, null, 1)));
        var herramienta = new OfertasEnElAsistente(ofertas, mock(PermissionGuard.class), evaluador, practicas, catalogo);
        for (String texto : List.of("termica", "abc7")) {
            var r = herramienta.ejecutar(actor, Map.of("texto", texto), ctx);
            assertThat(r.filas()).singleElement().satisfies(f -> assertThat(f)
                    .containsEntry("incluye_practica", "Terapia térmica").containsEntry("nombre", "Movimiento"));
            assertThat(r.advertencias()).anyMatch(a -> a.contains("arancel_vigente"));
            assertThat(r.enlace()).isEqualTo("/servicios/ofertas");
            // Es lo vigente hoy, no un rango: declarar periodo haria que el agente descarte el resultado.
            assertThat(r.advertencias()).noneMatch(a -> a.startsWith("Período consultado:"));
            assertThat(r.advertencias()).contains("Datos vigentes al 2026-03-01.");
            assertThat(r.advertencias()).map(PeriodoDeLaPregunta::vigencia).contains(hoy);
            for (String pregunta : List.of("¿cuánto sale mañana?", "¿qué ofertas hay este mes?"))
                assertThat(PeriodoDeLaPregunta.cobertura(pregunta, Map.of("texto", texto), r, hoy).descartaLasFilas())
                        .as(pregunta).isFalse();
        }
        assertThat(herramienta.descripcion()).contains("afiliado", "arancel_vigente").hasSizeLessThanOrEqualTo(300);
    }
}
