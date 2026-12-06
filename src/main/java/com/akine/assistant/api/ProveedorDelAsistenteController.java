package com.akine.assistant.api;

import com.akine.assistant.api.dto.CargarClaveDeAnthropicRequest;
import com.akine.assistant.api.dto.ElegirProveedorDelAsistenteRequest;
import com.akine.assistant.api.dto.ProveedorDelAsistenteResponse;
import com.akine.assistant.api.dto.PruebaDeClaveResponse;
import com.akine.assistant.application.ProveedorDelAsistenteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Con que modelo responde el asistente del centro y su clave de Anthropic
 * (docs/diseno/AKINE-asistente-clave-anthropic.md). Todo exige {@code tenant:update} (el ORG_ADMIN).
 * La clave entra por {@code PUT .../clave-anthropic} y no vuelve a salir.
 */
@RestController
@RequestMapping(path = "/api/v1/organizations/{orgId}/ia/asistente/proveedor",
		produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_PROBLEM_JSON_VALUE})
@Tag(name = "Modelo del asistente",
		description = "Con que modelo responde el asistente del centro: el del servidor o Claude con la clave del centro")
public class ProveedorDelAsistenteController {

	private final ProveedorDelAsistenteService servicio;
	private final AsistenteApiActor apiActor;

	public ProveedorDelAsistenteController(ProveedorDelAsistenteService servicio, AsistenteApiActor apiActor) {
		this.servicio = servicio;
		this.apiActor = apiActor;
	}

	@GetMapping
	@Operation(operationId = "getProveedorDelAsistente", summary = "Con que modelo responde el asistente del centro",
			description = "El modelo elegido y, si hay, los ultimos cuatro caracteres de la clave de Anthropic, quien "
					+ "la cargo y cuando. Nunca devuelve la clave. Requiere `tenant:update` (el ORG_ADMIN). "
					+ "Con el asistente apagado en el despliegue, 409 `asistente-deshabilitado`.")
	public ProveedorDelAsistenteResponse getProveedorDelAsistente(@PathVariable long orgId) {
		return ProveedorDelAsistenteResponse.de(servicio.ver(apiActor.current(), orgId));
	}

	@PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "elegirProveedorDelAsistente", summary = "Elegir el modelo del asistente del centro",
			description = """
					SERVIDOR: el modelo del servidor. CLAUDE: Claude con la clave del centro; si Claude no responde \
					(clave revocada, sin credito, caido), la pregunta la contesta el modelo del servidor. Elegir \
					CLAUDE sin clave cargada responde 409 `asistente-sin-clave`. Requiere `tenant:update`.""")
	public ProveedorDelAsistenteResponse elegirProveedorDelAsistente(@PathVariable long orgId,
			@RequestBody @Valid ElegirProveedorDelAsistenteRequest request) {
		return ProveedorDelAsistenteResponse.de(servicio.elegir(apiActor.current(), orgId, request.eleccion()));
	}

	@PutMapping(path = "/clave-anthropic", consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "cargarClaveDeAnthropic", summary = "Cargar la clave de API de Anthropic del centro",
			description = """
					Verifica la clave con Anthropic (consulta el modelo, sin generar texto ni gastar tokens) y, si \
					la acepta, la guarda cifrada y reemplaza a la anterior. No cambia el modelo elegido. Solo claves \
					de API (`sk-ant-api...`): un token de suscripcion o una clave de administracion responden 400. \
					Una clave que Anthropic rechaza, 400 `validation-error`; si no se pudo hablar con Anthropic, 503 \
					`clave-no-verificada` y no se guarda nada. Mas de seis verificaciones en diez minutos, 429 \
					`rate-limited`. Requiere `tenant:update`.""")
	public ProveedorDelAsistenteResponse cargarClaveDeAnthropic(@PathVariable long orgId,
			@RequestBody @Valid CargarClaveDeAnthropicRequest request) {
		return ProveedorDelAsistenteResponse.de(servicio.cargarClave(apiActor.current(), orgId, request.clave()));
	}

	@DeleteMapping(path = "/clave-anthropic")
	@Operation(operationId = "borrarClaveDeAnthropic", summary = "Borrar la clave de Anthropic del centro",
			description = "Borra la clave y vuelve al modelo del servidor. Requiere `tenant:update`.")
	public ProveedorDelAsistenteResponse borrarClaveDeAnthropic(@PathVariable long orgId) {
		return ProveedorDelAsistenteResponse.de(servicio.borrarClave(apiActor.current(), orgId));
	}

	@PostMapping(path = "/clave-anthropic/prueba")
	@Operation(operationId = "probarClaveDeAnthropic", summary = "Probar la clave de Anthropic guardada",
			description = "Vuelve a verificar la clave con Anthropic, sin generar texto ni cambiar nada. Sin clave, "
					+ "409 `asistente-sin-clave`. Cuenta para el limite de verificaciones. Requiere `tenant:update`.")
	public PruebaDeClaveResponse probarClaveDeAnthropic(@PathVariable long orgId) {
		return PruebaDeClaveResponse.de(servicio.probar(apiActor.current(), orgId));
	}
}
