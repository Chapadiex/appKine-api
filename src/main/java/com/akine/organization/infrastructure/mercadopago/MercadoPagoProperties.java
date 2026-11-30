package com.akine.organization.infrastructure.mercadopago;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Configuracion del pago con Mercado Pago Checkout Pro (27/11/2026, spec §9).
 *
 * <p>Las credenciales llegan por entorno ({@code AKINE_MP_*}) y nunca se versionan. El access token
 * y el secreto del webhook no se loguean: {@link #toString()} los tapa.
 *
 * @param enabled         interruptor del despliegue; apagado, las operaciones de pago responden 404
 * @param baseUrl         raiz de la API de Mercado Pago; un test la apunta a un servidor falso
 * @param accessToken     access token de la cuenta vendedora ({@code AKINE_MP_ACCESS_TOKEN})
 * @param webhookSecret   secreto para validar la firma de las notificaciones ({@code AKINE_MP_WEBHOOK_SECRET})
 * @param notificationUrl URL publica con HTTPS que recibe las notificaciones ({@code AKINE_MP_NOTIFICATION_URL})
 * @param publicWebUrl    raiz publica del frontend, para las URL de retorno ({@code AKINE_PUBLIC_WEB_URL})
 * @param connectTimeout  tope de conexion
 * @param readTimeout     tope de lectura
 */
@ConfigurationProperties(prefix = "akine.pago.mercadopago")
public record MercadoPagoProperties(
		@DefaultValue("false") boolean enabled,
		@DefaultValue("https://api.mercadopago.com") String baseUrl,
		String accessToken,
		String webhookSecret,
		String notificationUrl,
		String publicWebUrl,
		@DefaultValue("5s") Duration connectTimeout,
		@DefaultValue("10s") Duration readTimeout) {

	@Override
	public String toString() {
		return "MercadoPagoProperties[enabled=" + enabled + ", baseUrl=" + baseUrl
				+ ", accessToken=" + (vacio(accessToken) ? "(vacio)" : "***")
				+ ", webhookSecret=" + (vacio(webhookSecret) ? "(vacio)" : "***")
				+ ", notificationUrl=" + notificationUrl + ", publicWebUrl=" + publicWebUrl + "]";
	}

	static boolean vacio(String valor) {
		return valor == null || valor.isBlank();
	}
}
