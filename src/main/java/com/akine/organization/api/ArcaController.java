package com.akine.organization.api;

import com.akine.organization.api.dto.ArcaResponse;
import com.akine.organization.api.dto.CargarCertificadoArcaRequest;
import com.akine.organization.api.dto.PruebaArcaResponse;
import com.akine.organization.api.dto.SolicitarCertificadoArcaRequest;
import com.akine.organization.api.dto.SolicitudCertificadoArcaResponse;
import com.akine.organization.api.dto.UpdateArcaRequest;
import com.akine.organization.application.ArcaService;
import com.akine.organization.application.AuthorizationGuard;
import com.akine.platform.spi.tenant.TenantContextHolder;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Configuracion de ARCA del centro (docs/diseno/AKINE-arca.md). Todo exige {@code tenant:update}:
 * solo el ORG_ADMIN. La plataforma tiene su propia ruta ({@link PlatformArcaController}).
 */
@RestController
@RequestMapping(path = "/api/v1/organizations/{orgId}/arca", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "ARCA del centro", description = "Datos y certificado para autorizar comprobantes electronicos en ARCA")
public class ArcaController {

	private final ArcaService servicio;
	private final AuthorizationGuard authorizationGuard;
	private final TenantContextHolder tenantContextHolder;

	public ArcaController(ArcaService servicio, AuthorizationGuard authorizationGuard,
			TenantContextHolder tenantContextHolder) {
		this.servicio = servicio;
		this.authorizationGuard = authorizationGuard;
		this.tenantContextHolder = tenantContextHolder;
	}

	@GetMapping
	@Operation(operationId = "getArca", summary = "Configuracion de ARCA del centro",
			description = "Requiere tenant:update (solo el ORG_ADMIN). Un centro que nunca la edito responde "
					+ "SIN_CONFIGURAR, ambiente SIMULADO y version 0. Nunca trae la clave privada.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Configuracion",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = ArcaResponse.class))),
			@ApiResponse(responseCode = "403", description = "El actor no es ORG_ADMIN de la organizacion",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "No existe, esta dada de baja, o es de otro tenant",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<ArcaResponse> ver(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId) {
		exigirEditor(orgId);
		return ResponseEntity.ok(ArcaResponse.from(servicio.ver(orgId)));
	}

	@PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "updateArca", summary = "Guardar CUIT, condicion frente al IVA, punto de venta y ambiente",
			description = """
					Requiere tenant:update. Cambiar el CUIT o el ambiente descarta el ticket de acceso y la \
					ultima prueba. CUIT con digito verificador invalido: 400 validation-error con el campo. \
					Version vieja: 409 concurrent-modification.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Configuracion actualizada",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = ArcaResponse.class))),
			@ApiResponse(responseCode = "400", description = "Falta un dato o el CUIT no es valido",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "El actor no es ORG_ADMIN de la organizacion",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "No existe, esta dada de baja, o es de otro tenant",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "La version enviada quedo vieja: releer y reintentar",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<ArcaResponse> actualizar(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId,
			@Valid @RequestBody UpdateArcaRequest request) {
		Long actor = exigirEditor(orgId);
		return ResponseEntity.ok(ArcaResponse.from(servicio.actualizar(orgId, request.cuit(), request.condicionIva(),
				request.puntoVenta(), request.ambiente(), request.facturarCobrosAutomaticamente(), request.version(), actor)));
	}

	@PostMapping(path = "/solicitud-certificado", consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "solicitarCertificadoArca", summary = "Generar la clave y el pedido de certificado (CSR)",
			description = """
					Requiere tenant:update y el CUIT guardado (si no, 400 validation-error sobre cuit). Genera una \
					clave RSA 2048 que queda cifrada en AKINE y devuelve el CSR para subir a ARCA. Borra el \
					certificado anterior.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Pedido generado",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = SolicitudCertificadoArcaResponse.class))),
			@ApiResponse(responseCode = "400", description = "Falta el CUIT o la version",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "El actor no es ORG_ADMIN de la organizacion",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "No existe, esta dada de baja, o es de otro tenant",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "La version enviada quedo vieja: releer y reintentar",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<SolicitudCertificadoArcaResponse> solicitarCertificado(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId,
			@Valid @RequestBody SolicitarCertificadoArcaRequest request) {
		Long actor = exigirEditor(orgId);
		return ResponseEntity.ok(SolicitudCertificadoArcaResponse.from(
				servicio.solicitarCertificado(orgId, request.version(), actor)));
	}

	@PutMapping(path = "/certificado", consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "cargarCertificadoArca", summary = "Cargar el certificado que emitio ARCA",
			description = """
					Requiere tenant:update. Sin clave en el pedido se usa la generada en AKINE. Certificado \
					ilegible, vencido, de otro CUIT o que no corresponde a la clave: 400 validation-error con \
					el campo.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Certificado cargado",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = ArcaResponse.class))),
			@ApiResponse(responseCode = "400", description = "El certificado o la clave no sirven",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "El actor no es ORG_ADMIN de la organizacion",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "No existe, esta dada de baja, o es de otro tenant",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "La version enviada quedo vieja: releer y reintentar",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<ArcaResponse> cargarCertificado(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId,
			@Valid @RequestBody CargarCertificadoArcaRequest request) {
		Long actor = exigirEditor(orgId);
		return ResponseEntity.ok(ArcaResponse.from(servicio.cargarCertificado(
				orgId, request.certificadoPem(), request.clavePrivadaPem(), request.version(), actor)));
	}

	@PostMapping("/prueba")
	@Operation(operationId = "probarArca", summary = "Probar la conexion con ARCA",
			description = """
					Requiere tenant:update. Pide (o reusa) el ticket de WSAA, consulta el estado de WSFEv1 y \
					el ultimo comprobante del punto de venta. En SIMULADO no sale a la red. Una falla de ARCA \
					responde 200 con ok=false y la etapa: no es un error del pedido.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Resultado de la prueba",
					content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = PruebaArcaResponse.class))),
			@ApiResponse(responseCode = "403", description = "El actor no es ORG_ADMIN de la organizacion",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "No existe, esta dada de baja, o es de otro tenant",
					content = @Content(mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
							schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<PruebaArcaResponse> probar(
			@Parameter(description = "Identificador de la organizacion", example = "1") @PathVariable long orgId) {
		Long actor = exigirEditor(orgId);
		return ResponseEntity.ok(PruebaArcaResponse.from(servicio.probar(orgId, actor)));
	}

	private Long exigirEditor(long orgId) {
		ApiActor actor = ApiActor.current(tenantContextHolder);
		authorizationGuard.requireOrgDataEditor(
				actor.accountId(), orgId, actor.contextOrganizationId(), actor.platformAdmin());
		return actor.accountId();
	}
}
