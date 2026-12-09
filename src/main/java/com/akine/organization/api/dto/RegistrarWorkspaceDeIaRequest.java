package com.akine.organization.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

/** El workspace de Anthropic del cliente. Ambos campos son opcionales con la Admin API configurada. */
@Schema(name = "RegistrarWorkspaceDeIa")
public record RegistrarWorkspaceDeIaRequest(
		@Schema(description = "Id del workspace que el administrador creo a mano en Claude Console. Sin el, y con la "
				+ "Admin API configurada, se crea akine-centro-<orgId>-<slug>. Sin el y sin Admin API, 400",
				example = "wrkspc_01JwQvzvgPuU6a5uSb9vLmpp")
		@Size(max = 80, message = "El id del workspace admite hasta 80 caracteres")
		String workspaceId,
		@Schema(description = "Nombre del workspace, solo con workspaceId; sin el se usa el id",
				example = "akine-centro-7-kinesio-norte")
		@Size(max = 120, message = "El nombre admite hasta 120 caracteres")
		String nombre) {
}
