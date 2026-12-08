package com.akine.organization.infrastructure.arca;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code akine.arca}: integracion con ARCA (docs/diseno/AKINE-arca.md). El ambiente lo elige cada
 * centro; aca solo van las direcciones de los servicios y la clave para cifrar sus secretos.
 *
 * @param claveCifrado     clave del despliegue para cifrar la clave privada y el ticket. Vacia, se
 *                         deriva del secreto del JWT: cambiar ese secreto obliga a cargar de nuevo
 *                         los certificados
 * @param timeout          plazo de conexion y de lectura de cada llamada a ARCA
 */
@ConfigurationProperties(prefix = "akine.arca")
public record ArcaProperties(
		@DefaultValue("") String claveCifrado,
		@DefaultValue("https://wsaahomo.afip.gov.ar/ws/services/LoginCms") String wsaaHomologacion,
		@DefaultValue("https://wsaa.afip.gov.ar/ws/services/LoginCms") String wsaaProduccion,
		@DefaultValue("https://wswhomo.afip.gov.ar/wsfev1/service.asmx") String wsfeHomologacion,
		@DefaultValue("https://servicios1.afip.gov.ar/wsfev1/service.asmx") String wsfeProduccion,
		@DefaultValue("20s") Duration timeout) {
}
