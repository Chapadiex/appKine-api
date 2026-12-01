package com.akine.portal.api.dto;

import com.akine.activity.spi.ActividadDePersona.InscripcionDePersona;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "Una clase a la que el paciente esta inscripto")
public record PortalInscripcionResponse(long claseId, String titulo, long consultorioId, Instant inicio, Instant fin,
		@Schema(description = "RESERVADA, CONFIRMADA o LISTA_ESPERA") String estado,
		@Schema(description = "Lugar en la lista de espera, si esta en espera") Integer posicionEspera) {

	public static PortalInscripcionResponse de(InscripcionDePersona i) {
		return new PortalInscripcionResponse(i.claseId(), i.titulo(), i.consultorioId(), i.inicio(), i.fin(),
				i.estado(), i.posicionEspera());
	}
}
