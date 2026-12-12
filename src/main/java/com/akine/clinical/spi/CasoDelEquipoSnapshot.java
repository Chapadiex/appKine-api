package com.akine.clinical.spi;

import java.time.Instant;

/**
 * Un caso activo en cuyo equipo esta el profesional, para el seguimiento del asistente. Sin
 * contenido clinico: ni diagnostico ni objetivo.
 */
public record CasoDelEquipoSnapshot(long id, long historiaClinicaId, int numeroCaso, Instant abiertoEn) {
}
