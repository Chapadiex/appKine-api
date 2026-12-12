package com.akine.clinical.spi;

import java.time.Instant;

/**
 * Un adjunto de la historia, sin su contenido.
 *
 * @param titulo    el titulo o, si no tiene, el nombre del archivo
 * @param declarado lo aporto el paciente ({@code DECLARADO})
 */
public record AdjuntoDeLaHistoriaSnapshot(long id, String titulo, Instant subidoEn, boolean declarado) {
}
