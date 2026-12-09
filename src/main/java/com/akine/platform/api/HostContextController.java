package com.akine.platform.api;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.akine.platform.api.dto.HostContextResponse;
import com.akine.platform.spi.tenant.HostDelPedido;
import com.akine.platform.spi.tenant.HostDelPedidoHttp;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Donde esta parado el frontend: la raiz o el subdominio de un centro
 * (docs/diseno/multitenant-subdominios.md §3.4).
 *
 * <p>Lo resuelve {@code platform} con el {@code Host} del request antes de llegar aca; este
 * controller solo lo devuelve. Un subdominio que no es de ningun centro no llega: responde 404 el
 * filtro de host.
 */
@RestController
@Tag(name = "Platform", description = "Contrato tecnico: salud y versionado")
public class HostContextController {

	private final String dominioBase;

	public HostContextController(@Value("${akine.tenancy.base-domain:}") String dominioBase) {
		this.dominioBase = dominioBase == null ? "" : dominioBase.strip().toLowerCase(java.util.Locale.ROOT);
	}

	@GetMapping(path = "/api/v1/public/host-context", produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(
			operationId = "getHostContext",
			summary = "Contexto del host: raiz de la plataforma o subdominio de un centro",
			description = """
					Publico. Dice si el despliegue tiene subdominios por centro y, si los tiene, si el \
					pedido llego por el dominio raiz (landing, pedido de alta y consola de la plataforma) \
					o por el subdominio de un centro (login y aplicacion de ese centro), con su slug y su \
					nombre.

					El centro sale solo del Host del pedido. Con los subdominios apagados responde \
					subdominiosHabilitados=false y tipo RAIZ: todo funciona en un solo host, como antes.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Contexto del host",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = HostContextResponse.class))),
			@ApiResponse(responseCode = "404", description = "El subdominio no es de ningun centro vigente",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<HostContextResponse> hostContext(HttpServletRequest request) {
		HostDelPedido host = HostDelPedidoHttp.de(request);
		return ResponseEntity.ok(HostContextResponse.de(host, dominioBase));
	}
}
