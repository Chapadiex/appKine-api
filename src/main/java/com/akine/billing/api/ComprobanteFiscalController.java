package com.akine.billing.api;

import java.util.List;

import com.akine.billing.api.dto.ComprobanteFiscalResponse;
import com.akine.billing.api.dto.EnvioDeComprobanteRequest;
import com.akine.billing.api.dto.EnvioDeComprobanteResponse;
import com.akine.billing.application.FacturacionDeCobros;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Factura electronica de los cobros al paciente (ARCA, fase 2; docs/diseno/AKINE-arca-facturas.md).
 * Todo exige {@code cobro:register} en la sede; la nota de credito, ademas, {@code caja:operate},
 * como la anulacion del cobro.
 */
@RestController
@RequestMapping(
		path = "/api/v1/consultorios/{consultorioId}",
		produces = {MediaType.APPLICATION_JSON_VALUE, "application/problem+json"})
@Tag(name = "Facturas", description = "Factura electronica de los cobros y su nota de credito (ARCA)")
public class ComprobanteFiscalController {

	private static final int TAMANO_MAXIMO = 100;

	private final FacturacionDeCobros facturacion;
	private final BillingApiActor apiActor;

	public ComprobanteFiscalController(FacturacionDeCobros facturacion, BillingApiActor apiActor) {
		this.facturacion = facturacion;
		this.apiActor = apiActor;
	}

	@PostMapping("/cobros/{cobroId}/factura")
	@Operation(
			operationId = "facturarCobro",
			summary = "Facturar un cobro",
			description = """
					Pide a ARCA la factura del cobro (C o B segun la condicion del centro) a consumidor \
					final, con el DNI del paciente si lo tiene. **Reintenta** la factura rechazada y no \
					hace nada si ya esta autorizada: un doble click no factura dos veces.

					Un rechazo de ARCA **no es un error HTTP**: la respuesta es 200 con la factura en \
					`RECHAZADO` y su `detalleRechazo`. Devuelve todos los comprobantes del cobro.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Los comprobantes del cobro"),
			@ApiResponse(responseCode = "403", description = "Sin `cobro:register` en esa sede, o sin contexto",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "El cobro o la sede no existen, o son de otro tenant",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "Cobro anulado (`cobro-anulado`) o el centro no tiene ARCA "
					+ "lista para facturar (`arca-no-configurada`)",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public List<ComprobanteFiscalResponse> facturarCobro(@PathVariable long consultorioId,
			@PathVariable long cobroId) {
		return ComprobanteFiscalResponse.de(facturacion.facturar(apiActor.current(), consultorioId, cobroId));
	}

	@PostMapping("/cobros/{cobroId}/factura/nota-de-credito")
	@Operation(
			operationId = "emitirNotaDeCreditoDeCobro",
			summary = "Emitir la nota de credito de un cobro anulado",
			description = """
					La nota de credito sale sola al anular un cobro facturado; esto la **reintenta** si \
					ARCA la rechazo. Si la factura nunca se autorizo, la cancela sin pedir nada a ARCA. \
					Exige `cobro:register` y `caja:operate`, como la anulacion.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Los comprobantes del cobro"),
			@ApiResponse(responseCode = "403", description = "Sin `cobro:register` o `caja:operate` en esa sede",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "El cobro o la sede no existen, o son de otro tenant",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description = "El cobro sigue vigente (`cobro-no-anulado`)",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public List<ComprobanteFiscalResponse> emitirNotaDeCreditoDeCobro(@PathVariable long consultorioId,
			@PathVariable long cobroId) {
		return ComprobanteFiscalResponse.de(facturacion.notaDeCredito(apiActor.current(), consultorioId, cobroId));
	}

	@GetMapping("/cobros/{cobroId}/comprobantes")
	@Operation(operationId = "listarComprobantesDeCobro", summary = "Factura y nota de credito de un cobro",
			description = "Todos los comprobantes del cobro, del primero al ultimo, cancelados incluidos.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Los comprobantes del cobro; vacio si no se facturo"),
			@ApiResponse(responseCode = "403", description = "Sin `cobro:register` en esa sede, o sin contexto",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "El cobro o la sede no existen, o son de otro tenant",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public List<ComprobanteFiscalResponse> listarComprobantesDeCobro(@PathVariable long consultorioId,
			@PathVariable long cobroId) {
		return ComprobanteFiscalResponse.de(facturacion.delCobro(apiActor.current(), consultorioId, cobroId));
	}

	@GetMapping("/comprobantes-fiscales")
	@Operation(operationId = "listarComprobantesFiscales", summary = "Comprobantes fiscales de la sede",
			description = "Facturas y notas de credito de la sede, del mas nuevo al mas viejo.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "Una pagina de comprobantes"),
			@ApiResponse(responseCode = "403", description = "Sin `cobro:register` en esa sede, o sin contexto",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "La sede no existe o es de otro tenant",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ComprobanteFiscalResponse.Pagina listarComprobantesFiscales(@PathVariable long consultorioId,
			@Parameter(description = "Numero de pagina, base cero", example = "0")
			@RequestParam(defaultValue = "0") int page,
			@Parameter(description = "Elementos por pagina. Se acota a 100", example = "20")
			@RequestParam(defaultValue = "20") int size) {
		return ComprobanteFiscalResponse.Pagina.de(facturacion.deLaSede(apiActor.current(), consultorioId,
				PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), TAMANO_MAXIMO))));
	}

	@GetMapping(path = "/comprobantes-fiscales/{comprobanteId}/pdf",
			produces = {MediaType.APPLICATION_PDF_VALUE, "application/problem+json"})
	@Operation(operationId = "descargarComprobanteFiscal", summary = "PDF de un comprobante autorizado",
			description = """
					Una pagina A4 con el emisor, el receptor, el importe, el CAE y el QR de ARCA \
					(RG 4892). Los del ambiente simulado dicen que no tienen validez fiscal.""")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "El PDF",
					content = @Content(mediaType = MediaType.APPLICATION_PDF_VALUE,
							schema = @Schema(type = "string", format = "binary"))),
			@ApiResponse(responseCode = "403", description = "Sin `cobro:register` en esa sede, o sin contexto",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "No existe, es de otra sede o todavia no esta autorizado",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public ResponseEntity<byte[]> descargarComprobanteFiscal(@PathVariable long consultorioId,
			@PathVariable long comprobanteId) {
		FacturacionDeCobros.ComprobanteImpreso impreso =
				facturacion.pdf(apiActor.current(), consultorioId, comprobanteId);
		return ResponseEntity.ok()
				.header(HttpHeaders.CONTENT_DISPOSITION,
						ContentDisposition.inline().filename(impreso.nombreArchivo()).build().toString())
				.contentType(MediaType.APPLICATION_PDF)
				.body(impreso.contenido());
	}

	@PostMapping("/comprobantes-fiscales/{comprobanteId}/envio")
	@ResponseStatus(HttpStatus.ACCEPTED)
	@Operation(operationId = "reenviarComprobanteFiscal", summary = "Reenviar un comprobante por correo",
			description = """
					Vuelve a mandar el comprobante autorizado al correo del paciente, con el PDF adjunto. \
					La factura ya sale sola al autorizarse; esto la manda otra vez. Cada pedido es un envio \
					nuevo, y con `destinatario` sale a ese correo sin tocar la ficha. El correo sale despues, \
					por el outbox: 202 dice que quedo en cola, no que llego.""")
	@ApiResponses({
			@ApiResponse(responseCode = "202", description = "El correo quedo en cola; dice a que direccion sale"),
			@ApiResponse(responseCode = "400", description = "El correo no tiene un formato valido",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "403", description = "Sin `cobro:register` en esa sede, o sin contexto",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "404", description = "No existe, es de otra sede o todavia no esta autorizado",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class))),
			@ApiResponse(responseCode = "409", description =
					"Sin `destinatario` y el paciente no tiene correo cargado (`paciente-sin-correo`)",
					content = @Content(schema = @Schema(implementation = ProblemDetail.class)))})
	public EnvioDeComprobanteResponse reenviarComprobanteFiscal(@PathVariable long consultorioId,
			@PathVariable long comprobanteId,
			@Valid @RequestBody(required = false) EnvioDeComprobanteRequest pedido) {
		return new EnvioDeComprobanteResponse(facturacion.reenviar(apiActor.current(), consultorioId, comprobanteId,
				pedido == null ? null : pedido.destinatario()));
	}
}
