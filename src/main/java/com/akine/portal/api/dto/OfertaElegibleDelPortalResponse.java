package com.akine.portal.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Una oferta individual activa del centro que se puede marcar como reservable desde el portal")
public record OfertaElegibleDelPortalResponse(long ofertaId, String nombre, String consultorioNombre) {
}
