package com.akine.person.application;

import com.akine.person.domain.AdjuntoAdministrativo;
import com.akine.person.domain.DocumentoDePrestacion;

import java.time.Instant;

/**
 * Un documento de prestacion con los datos de su archivo. Sin {@code storageKey}, como
 * {@link AdjuntoView}.
 *
 * <p>Los cuatro datos del archivo viajan nulos (y el tamano en cero) solo si el adjunto ya no
 * resuelve, que no deberia pasar: hay FK.
 */
public record DocumentoDePrestacionView(
		long id,
		String tipo,
		boolean oficial,
		long adjuntoId,
		String titulo,
		String nombreArchivo,
		String contentType,
		long tamanoBytes,
		Long turnoId,
		Long sesionId,
		Long ordenId,
		Long autorizacionId,
		long cargadoPor,
		Instant cargadoEn,
		long version) {

	static DocumentoDePrestacionView de(DocumentoDePrestacion documento, AdjuntoAdministrativo adjunto) {
		return new DocumentoDePrestacionView(
				documento.getId(),
				documento.getTipo().name(),
				documento.isOficial(),
				documento.getAdjuntoId(),
				adjunto == null ? null : adjunto.getTitulo(),
				adjunto == null ? null : adjunto.getNombreArchivo(),
				adjunto == null ? null : adjunto.getContentType(),
				adjunto == null ? 0L : adjunto.getTamanoBytes(),
				documento.getTurnoId(),
				documento.getSesionId(),
				documento.getOrdenId(),
				documento.getAutorizacionId(),
				documento.getCargadoPor(),
				documento.getCargadoEn(),
				documento.getVersion());
	}
}
