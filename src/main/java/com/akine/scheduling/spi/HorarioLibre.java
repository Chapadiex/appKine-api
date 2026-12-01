package com.akine.scheduling.spi;

import java.time.Instant;

public record HorarioLibre(Instant desde, Instant hasta, Long profesionalId, String profesionalNombre) {
}
