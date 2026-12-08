package com.akine.billing.api.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.akine.billing.application.ComprobanteFiscalView;
import com.akine.billing.domain.ClaseComprobanteFiscal;
import com.akine.billing.domain.EstadoComprobanteFiscal;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.data.domain.Page;

@Schema(name = "ComprobanteFiscal", description = "Factura electronica de un cobro, o la nota de credito que la cancela")
public record ComprobanteFiscalResponse(

		@Schema(example = "12", requiredMode = Schema.RequiredMode.REQUIRED) long id,

		@Schema(description = "Cobro que documenta", example = "345", requiredMode = Schema.RequiredMode.REQUIRED)
		long cobroId,

		@Schema(example = "FACTURA", requiredMode = Schema.RequiredMode.REQUIRED) ClaseComprobanteFiscal clase,

		@Schema(description = "En la nota de credito, la factura que cancela", example = "11", nullable = true)
		Long comprobanteAsociadoId,

		@Schema(description = "`PENDIENTE`: esperando a ARCA. `AUTORIZADO`: tiene CAE. `RECHAZADO`: ARCA no lo autorizo, "
				+ "se reintenta. `CANCELADO`: el cobro se anulo antes de autorizarlo",
				example = "AUTORIZADO", requiredMode = Schema.RequiredMode.REQUIRED)
		EstadoComprobanteFiscal estado,

		@Schema(description = "Ambiente de ARCA que lo autorizo; `SIMULADO` no tiene validez fiscal", example = "SIMULADO",
				nullable = true)
		String ambiente,

		@Schema(example = "20123456786", nullable = true) String cuitEmisor,

		@Schema(description = "Codigo de ARCA: 11 factura C, 6 factura B, 13 y 8 sus notas de credito", example = "11",
				nullable = true)
		Integer tipoComprobante,

		@Schema(example = "C", nullable = true) String letra,

		@Schema(description = "Punto de venta y numero", example = "00003-00000012", nullable = true) String numero,

		@Schema(description = "Fecha de emision", nullable = true) LocalDate fecha,

		@Schema(example = "8500.00", requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal importe,

		@Schema(example = "ARS", requiredMode = Schema.RequiredMode.REQUIRED) String moneda,

		@Schema(description = "96 DNI, 99 consumidor final sin identificar", example = "96", nullable = true)
		Integer receptorDocTipo,

		@Schema(example = "30123456", nullable = true) Long receptorDocNro,

		@Schema(example = "Gomez, Ana", nullable = true) String receptorNombre,

		@Schema(example = "70417054367476", nullable = true) String cae,

		@Schema(nullable = true) LocalDate caeVence,

		@Schema(description = "Por que ARCA no lo autorizo, apto para mostrar", nullable = true) String detalleRechazo,

		@Schema(description = "Veces que se le pidio a ARCA", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
		int intentos,

		@Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant creadoEn) {

	public static ComprobanteFiscalResponse de(ComprobanteFiscalView v) {
		return new ComprobanteFiscalResponse(v.id(), v.cobroId(), v.clase(), v.comprobanteAsociadoId(), v.estado(),
				v.ambiente(), v.cuitEmisor(), v.tipoComprobante(), v.letra(), v.numero(), v.fecha(), v.importe(),
				v.moneda(), v.receptorDocTipo(), v.receptorDocNro(), v.receptorNombre(), v.cae(), v.caeVence(),
				v.detalleRechazo(), v.intentos(), v.creadoEn());
	}

	public static List<ComprobanteFiscalResponse> de(List<ComprobanteFiscalView> vistas) {
		return vistas.stream().map(ComprobanteFiscalResponse::de).toList();
	}

	@Schema(name = "PaginaDeComprobantesFiscales", description = "Comprobantes de la sede, del mas nuevo al mas viejo. "
			+ "Misma forma que el resto de los listados paginados de la API.")
	public record Pagina(
			@Schema(description = "Comprobantes de esta pagina") List<ComprobanteFiscalResponse> content,
			@Schema(description = "Numero de pagina devuelta, base cero", example = "0") int page,
			@Schema(description = "Cantidad de elementos por pagina", example = "20") int size,
			@Schema(description = "Cantidad total de comprobantes", example = "3") long totalElements,
			@Schema(description = "Cantidad total de paginas", example = "1") int totalPages) {

		public static Pagina de(Page<ComprobanteFiscalView> pagina) {
			return new Pagina(pagina.getContent().stream().map(ComprobanteFiscalResponse::de).toList(),
					pagina.getNumber(), pagina.getSize(), pagina.getTotalElements(), pagina.getTotalPages());
		}
	}
}
