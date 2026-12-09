package com.akine.organization.api.dto;

import com.akine.organization.application.IaDePlataformaService.Vista;
import com.akine.organization.spi.NivelIa;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.List;

/**
 * La IA de un centro vista por la administracion de plataforma. Solo con IA integrada trae algo mas que la
 * nivel: con IA propia o sin IA la plataforma no ve consumo, modelo ni datos de la clave. Nunca trae
 * una clave, solo sus ultimos cuatro caracteres.
 */
@Schema(name = "IaDePlataforma")
public record IaDePlataformaResponse(
		@Schema(description = "INTEGRADA, PROPIA o NINGUNA. Solo con INTEGRADA viaja el resto",
				requiredMode = Schema.RequiredMode.REQUIRED)
		NivelIa nivelIa,
		@Schema(description = "Solo INTEGRADA. FALTA_CLAVE: sin clave cargada. ACTIVA: clave utilizable y sin error en la "
				+ "ultima consulta del asistente. NO_FUNCIONA: la clave no se descifra o la ultima consulta fallo",
				allowableValues = {"FALTA_CLAVE", "ACTIVA", "NO_FUNCIONA"})
		String estado,
		@Schema(description = "Solo INTEGRADA. El workspace de Anthropic del cliente, si ya se creo o registro")
		WorkspaceDeIa workspace,
		@Schema(description = "Solo INTEGRADA y con clave cargada")
		ClaveDeIaDePlataforma clave,
		@Schema(description = "Solo INTEGRADA. El modelo con el que se atiende el centro", example = "claude-sonnet-5-5")
		String modelo,
		@Schema(description = "Solo INTEGRADA. Cuando respondio por ultima vez el asistente del centro con la clave "
				+ "actual (de la auditoria, sin contenidos)")
		Instant ultimaConsultaRespondida,
		@Schema(description = "Solo INTEGRADA y con NO_FUNCIONA. Que fallo, sin contenidos")
		UltimoErrorDeIa ultimoError,
		@Schema(description = "La Admin API de Anthropic esta configurada (AKINE_ANTHROPIC_ADMIN_KEY). Sin ella la "
				+ "plataforma trabaja en modo manual: crea el workspace y la clave en Claude Console",
				requiredMode = Schema.RequiredMode.REQUIRED)
		boolean adminConfigurada,
		@Schema(description = "Solo INTEGRADA. Modelos que se pueden asignar al centro (lista cerrada)")
		List<String> modelosPermitidos,
		@Schema(description = "Solo INTEGRADA. Mes en curso: consumo estimado en USD, costo oficial de Anthropic (si la "
				+ "sincronizacion esta activa), cupo, porcentaje, consultas restantes y fecha estimada de agotamiento. "
				+ "Con PROPIA la plataforma no ve consumo")
		ConsumoDeIaResponse consumo) {

	@Schema(name = "WorkspaceDeIa")
	public record WorkspaceDeIa(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "wrkspc_01JwQvzvgPuU6a5uSb9vLmpp")
			String id,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "akine-centro-7-kinesio-norte")
			String nombre) {
	}

	@Schema(name = "ClaveDeIaDePlataforma")
	public record ClaveDeIaDePlataforma(
			@Schema(description = "Los ultimos cuatro caracteres, para reconocerla en Claude Console",
					requiredMode = Schema.RequiredMode.REQUIRED, example = "x7Qa")
			String ultimos4,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED)
			Instant cargadaEn,
			@Schema(description = "false si no se puede descifrar (cambio AKINE_IA_CLAVE): hay que volver a cargarla",
					requiredMode = Schema.RequiredMode.REQUIRED)
			boolean utilizable) {
	}

	@Schema(name = "UltimoErrorDeIa")
	public record UltimoErrorDeIa(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String detalle,
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant ocurridoEn) {
	}

	public static IaDePlataformaResponse de(Vista v) {
		return new IaDePlataformaResponse(v.nivelIa(), v.estado() == null ? null : v.estado().name(),
				v.workspace() == null ? null : new WorkspaceDeIa(v.workspace().workspaceId(), v.workspace().nombre()),
				v.clave() == null ? null
						: new ClaveDeIaDePlataforma(v.clave().ultimos4(), v.clave().cargadaEn(), v.clave().utilizable()),
				v.modelo(), v.ultimaConsultaRespondida(),
				v.ultimoError() == null ? null : new UltimoErrorDeIa(v.ultimoError().detalle(), v.ultimoError().ocurridoEn()),
				v.adminConfigurada(), v.modelosPermitidos(),
				v.consumo() == null ? null : ConsumoDeIaResponse.deLaPlataforma(v.consumo()));
	}
}
