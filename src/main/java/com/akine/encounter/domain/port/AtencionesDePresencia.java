package com.akine.encounter.domain.port;

import java.time.Instant;
import java.util.List;

/** Lectura mínima de presencia, sin contenido clínico. El llamador autoriza y delimita el alcance. */
public interface AtencionesDePresencia {
 record Filtro(long organizacion, long sede, Instant desde, Instant hasta, List<Long> historias,
               List<Long> profesionales, String estado, Boolean conTurno) {}
 record Fila(long sesion, long historia, Instant inicio, String estado, long oferta, long profesional, boolean conTurno) {}
 record Resultado(long total, List<Fila> filas) {}
 Resultado consultar(Filtro filtro);
}
