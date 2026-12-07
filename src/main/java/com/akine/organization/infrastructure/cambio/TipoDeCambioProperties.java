package com.akine.organization.infrastructure.cambio;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Tipo de cambio traido de internet (06/12/2026).
 *
 * <p>La fuente es dolarapi.com, que publica gratis y sin clave el dolar oficial del Banco Nacion.
 * El job la consulta cada {@code intervalo} y solo inserta un tipo de cambio cuando el valor cambio;
 * la consola de plataforma tiene ademas un boton para traerlo en el momento. Apagado, el boton
 * responde 503 y el tipo de cambio se carga a mano como antes.
 *
 * @param enabled  consulta a internet prendida (boton y job)
 * @param job      job periodico prendido; sin efecto si {@code enabled} es falso
 * @param baseUrl  raiz de dolarapi.com, o de un espejo, sin barra final
 * @param casa     cotizacion de dolarapi a usar: {@code oficial} (Banco Nacion, venta)
 * @param timeout  tope de conexion y de lectura por consulta
 */
@ConfigurationProperties(prefix = "akine.tipo-de-cambio")
public record TipoDeCambioProperties(
		@DefaultValue("true") boolean enabled,
		@DefaultValue("true") boolean job,
		@DefaultValue("https://dolarapi.com") String baseUrl,
		@DefaultValue("oficial") String casa,
		@DefaultValue("5s") Duration timeout) {
}
