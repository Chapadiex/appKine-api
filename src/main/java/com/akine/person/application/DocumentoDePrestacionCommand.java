package com.akine.person.application;

import com.akine.person.domain.TipoDocumentoDePrestacion;

/**
 * Un documento de la obra social que se adjunta a una prestacion (RQ-REC-09).
 *
 * <p>Trae {@code byte[]} y no un {@code MultipartFile}, igual que {@link AdjuntoAltaCommand}. Al
 * menos uno de los cuatro destinos tiene que venir.
 *
 * @param turnoId  turno al que se adjunta; id de scheduling, no se valida aca
 * @param sesionId sesion a la que se adjunta; id de encounter, no se valida aca
 */
public record DocumentoDePrestacionCommand(
		TipoDocumentoDePrestacion tipo,
		String titulo,
		String nombreArchivo,
		String contentTypeDeclarado,
		byte[] contenido,
		Long turnoId,
		Long sesionId,
		Long ordenId,
		Long autorizacionId) {
}
