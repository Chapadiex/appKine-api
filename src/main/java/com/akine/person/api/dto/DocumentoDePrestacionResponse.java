package com.akine.person.api.dto;

import com.akine.person.application.DocumentoDePrestacionView;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

/**
 * Un documento de prestacion tal como sale por la API. No lleva ninguna ruta: el archivo se pide
 * por {@code id} al endpoint de contenido, que autoriza cada llamada.
 */
@Schema(name = "DocumentoDePrestacion",
		description = "Documento de la obra social adjunto a un turno, una sesion, una orden o "
				+ "una autorizacion. El archivo es un adjunto del paciente")
public record DocumentoDePrestacionResponse(

		@Schema(description = "Identificador del documento de prestacion", example = "31")
		long id,

		@Schema(description = "Que papel es", example = "ORDEN",
				allowableValues = {"ORDEN", "AUTORIZACION", "BONO", "PLANILLA", "OTRO"})
		String tipo,

		@Schema(description = "Si es el documento que la obra social pide para liquidar",
				example = "true")
		boolean oficial,

		@Schema(description = "Adjunto del paciente que guarda el archivo", example = "17")
		long adjuntoId,

		@Schema(description = "Titulo con el que se describio, o null", nullable = true)
		String titulo,

		@Schema(description = "Nombre original del archivo", example = "orden.pdf")
		String nombreArchivo,

		@Schema(description = "Tipo detectado por los bytes", example = "application/pdf")
		String contentType,

		@Schema(description = "Tamano en bytes", example = "184320")
		long tamanoBytes,

		@Schema(description = "Turno al que se adjunto, o null", example = "880", nullable = true)
		Long turnoId,

		@Schema(description = "Sesion a la que se adjunto, o null", example = "77", nullable = true)
		Long sesionId,

		@Schema(description = "Orden medica que respalda, o null", example = "12", nullable = true)
		Long ordenId,

		@Schema(description = "Autorizacion que respalda, o null", example = "9", nullable = true)
		Long autorizacionId,

		@Schema(description = "Cuenta que lo adjunto", example = "8")
		long cargadoPor,

		@Schema(description = "Instante UTC en que se adjunto")
		Instant cargadoEn,

		@Schema(description = "Version para el bloqueo optimista", example = "0")
		long version) {

	public static DocumentoDePrestacionResponse from(DocumentoDePrestacionView view) {
		return new DocumentoDePrestacionResponse(
				view.id(),
				view.tipo(),
				view.oficial(),
				view.adjuntoId(),
				view.titulo(),
				view.nombreArchivo(),
				view.contentType(),
				view.tamanoBytes(),
				view.turnoId(),
				view.sesionId(),
				view.ordenId(),
				view.autorizacionId(),
				view.cargadoPor(),
				view.cargadoEn(),
				view.version());
	}
}
