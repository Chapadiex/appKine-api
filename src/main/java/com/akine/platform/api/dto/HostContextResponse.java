package com.akine.platform.api.dto;

import com.akine.platform.spi.tenant.HostDelPedido;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Donde llego el pedido: el dominio raiz o el subdominio de un centro")
public record HostContextResponse(
		@Schema(description = "Si el despliegue tiene un subdominio por centro. false = un solo host, todo como antes",
				example = "true")
		boolean subdominiosHabilitados,
		@Schema(description = "Dominio raiz del despliegue, sin esquema ni puerto; null con los subdominios apagados",
				example = "akine.app", nullable = true)
		String dominioBase,
		@Schema(description = "RAIZ: landing, pedido de alta y consola de la plataforma. TENANT: subdominio de un centro",
				example = "TENANT")
		Tipo tipo,
		@Schema(description = "Subdominio del centro; solo en TENANT", example = "kine-norte", nullable = true)
		String slug,
		@Schema(description = "Nombre del centro; solo en TENANT", example = "Centro Kine Norte", nullable = true)
		String nombreCentro) {

	public enum Tipo { RAIZ, TENANT }

	public static HostContextResponse de(HostDelPedido host, String dominioBase) {
		if (!host.subdominios()) {
			return new HostContextResponse(false, null, Tipo.RAIZ, null, null);
		}
		if (host.esTenant()) {
			return new HostContextResponse(true, dominioBase, Tipo.TENANT, host.slug(), host.nombreCentro());
		}
		return new HostContextResponse(true, dominioBase, Tipo.RAIZ, null, null);
	}
}
