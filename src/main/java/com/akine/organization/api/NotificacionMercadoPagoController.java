package com.akine.organization.api;

import com.akine.organization.application.PasarelaDePago;
import com.akine.organization.application.PasarelaDePago.PagoInformado;
import com.akine.organization.application.ProcesadorDeDebito;
import com.akine.organization.application.ProcesadorDePago;
import com.akine.organization.application.VerificadorDeNotificacion;
import com.akine.organization.domain.exception.PagoNoDisponibleException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Notificaciones de Mercado Pago (27/11/2026, spec §6.2). Publica, sin sesion y fuera del contexto
 * de tenant; limitada por IP en {@code RateLimitFilter}.
 *
 * <p>Del cuerpo sólo se toman el tipo y el id del pago, que tambien pueden venir por query
 * ({@code type}/{@code data.id} de los webhooks o {@code topic}/{@code id} de IPN). Lo que se
 * procesa sale siempre de consultar el pago a Mercado Pago con el access token: una notificacion
 * falsa sin firma solo provoca una consulta.
 *
 * <ul>
 *   <li>pago en linea apagado → 404;</li>
 *   <li>firma presente con HMAC invalido → 401 y nada mas; sin firma, o con un {@code ts} viejo
 *       (los reintentos de Mercado Pago conservan el original) → log y sigue;</li>
 *   <li>otro tipo que {@code payment}, pago inexistente o intento desconocido → 200;</li>
 *   <li>cualquier error inesperado → 500, para que Mercado Pago reintente.</li>
 * </ul>
 */
@RestController
@Tag(name = "Pagos", description = "Precios de la suscripcion, cotizacion y pago con Mercado Pago, del centro y de la plataforma")
public class NotificacionMercadoPagoController {

	static final String RUTA = "/api/v1/public/mercadopago/notificaciones";

	private static final Logger log = LoggerFactory.getLogger(NotificacionMercadoPagoController.class);
	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final PasarelaDePago pasarela;
	private final VerificadorDeNotificacion firma;
	private final ProcesadorDePago procesador;
	private final ProcesadorDeDebito procesadorDeDebito;

	public NotificacionMercadoPagoController(PasarelaDePago pasarela, VerificadorDeNotificacion firma,
			ProcesadorDePago procesador, ProcesadorDeDebito procesadorDeDebito) {
		this.procesadorDeDebito = procesadorDeDebito;
		this.pasarela = pasarela;
		this.firma = firma;
		this.procesador = procesador;
	}

	@PostMapping(path = RUTA)
	@Operation(
			operationId = "recibirNotificacionDeMercadoPago",
			summary = "Notificacion de pago de Mercado Pago",
			description = """
					Publica: la llama Mercado Pago. Valida x-signature si viene, consulta el pago con el \
					access token y lo aplica al intento por external_reference. Idempotente. Con el pago \
					en linea apagado responde 404.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Recibida (procesada o ignorada)"),
			@ApiResponse(responseCode = "401", description = "Firma presente con HMAC invalido"),
			@ApiResponse(responseCode = "404", description = "Pago en linea apagado"),
			@ApiResponse(responseCode = "500", description = "Error inesperado; Mercado Pago reintenta")})
	public ResponseEntity<Void> recibir(
			@RequestHeader(name = "x-signature", required = false) String xSignature,
			@RequestHeader(name = "x-request-id", required = false) String xRequestId,
			@RequestParam(name = "type", required = false) String type,
			@RequestParam(name = "topic", required = false) String topic,
			@RequestParam(name = "data.id", required = false) String dataId,
			@RequestParam(name = "id", required = false) String id,
			@RequestBody(required = false) String cuerpo) {
		if (!pasarela.habilitada()) {
			return ResponseEntity.notFound().build();
		}
		JsonNode json = leer(cuerpo);
		String tipo = primero(type, topic, texto(json, "type"), texto(json, "topic"));
		String pagoId = primero(dataId, id, json == null ? null : texto(json.get("data"), "id"));

		if (xSignature == null || xSignature.isBlank()) {
			log.warn("Notificacion de Mercado Pago sin firma: tipo={} pago={}", tipo, pagoId);
		} else if (!firma.configurado()) {
			log.warn("Notificacion de Mercado Pago firmada sin secreto configurado para verificarla: pago={}", pagoId);
		} else {
			switch (firma.verificar(xSignature, xRequestId, pagoId, Instant.now())) {
				case INVALIDA -> {
					log.warn("Notificacion de Mercado Pago con firma invalida: tipo={} pago={}", tipo, pagoId);
					return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
				}
				// Un reintento de Mercado Pago conserva el ts original (spec §15.2): se trata como sin
				// firma y sigue, porque lo que protege es volver a consultar el pago.
				case VENCIDA -> log.warn("Notificacion de Mercado Pago con firma vencida (reintento): tipo={} pago={}",
						tipo, pagoId);
				case VALIDA -> {
				}
			}
		}

		if (DEBITO.contains(tipo == null ? "" : tipo.toLowerCase(Locale.ROOT))) {
			return debito(tipo.toLowerCase(Locale.ROOT), pagoId);
		}
		// Los ids de pago de Mercado Pago son numericos: cualquier otra cosa no se consulta.
		if (!"payment".equalsIgnoreCase(tipo) || pagoId == null || !pagoId.matches("\\d{1,30}")) {
			return ResponseEntity.ok().build();
		}
		try {
			Optional<PagoInformado> pago = pasarela.consultarPago(pagoId);
			if (pago.isEmpty()) {
				log.warn("Mercado Pago no conoce el pago notificado: pago={}", pagoId);
				return ResponseEntity.ok().build();
			}
			procesador.procesar(pago.get());
			return ResponseEntity.ok().build();
		} catch (PagoNoDisponibleException error) {
			// Solo el mensaje: la causa de Spring trae el cuerpo de la respuesta de Mercado Pago.
			log.error("Mercado Pago no respondio al procesar la notificacion: pago={} motivo={}", pagoId,
					error.getMessage());
			return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
		} catch (RuntimeException error) {
			log.error("No se pudo procesar la notificacion de Mercado Pago: pago={}", pagoId, error);
			return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
		}
	}

	/** Tipos de notificacion del debito automatico (V71): la suscripcion y cada cobro mensual. */
	private static final Set<String> DEBITO =
			Set.of("subscription_preapproval", "subscription_authorized_payment");

	/**
	 * Notificaciones del debito automatico. Se procesan aunque el alta este apagada: un debito que ya
	 * existe sigue cobrando y la plata tiene que extender el acceso (diseno §6.5). Mismo criterio de
	 * errores que un pago: 200 si no hay nada que hacer, 500 para que Mercado Pago reintente.
	 */
	private ResponseEntity<Void> debito(String tipo, String id) {
		if (id == null || !id.matches("[A-Za-z0-9-]{1,64}")) {
			return ResponseEntity.ok().build();
		}
		try {
			if ("subscription_preapproval".equals(tipo)) {
				pasarela.consultarSuscripcion(id).ifPresentOrElse(procesadorDeDebito::procesarSuscripcion,
						() -> log.warn("Mercado Pago no conoce la suscripcion notificada: preapproval={}", id));
			} else {
				pasarela.consultarCobroAutorizado(id).ifPresentOrElse(procesadorDeDebito::procesarCobro,
						() -> log.warn("Mercado Pago no conoce el cobro notificado: cobro={}", id));
			}
			return ResponseEntity.ok().build();
		} catch (PagoNoDisponibleException error) {
			log.error("Mercado Pago no respondio al procesar la notificacion del debito: tipo={} id={} motivo={}",
					tipo, id, error.getMessage());
			return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
		} catch (RuntimeException error) {
			log.error("No se pudo procesar la notificacion del debito: tipo={} id={}", tipo, id, error);
			return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
		}
	}

	private static JsonNode leer(String cuerpo) {
		if (cuerpo == null || cuerpo.isBlank()) {
			return null;
		}
		try {
			JsonNode json = JSON.readTree(cuerpo);
			return json != null && json.isObject() ? json : null;
		} catch (JacksonException e) {
			return null;
		}
	}

	private static String texto(JsonNode nodo, String campo) {
		if (nodo == null) {
			return null;
		}
		JsonNode valor = nodo.get(campo);
		return valor == null || valor.isNull() || !valor.isValueNode() ? null : valor.asString();
	}

	private static String primero(String... valores) {
		for (String valor : valores) {
			if (valor != null && !valor.isBlank()) {
				return valor.strip();
			}
		}
		return null;
	}
}
