package com.akine.assistant.application;

/** Un pasaje de la bibliografia que respalda la respuesta; {@code extracto} es su principio. */
public record FuenteDelAsistente(long libroId, String titulo, int paginaDesde, int paginaHasta, String extracto) {
}
