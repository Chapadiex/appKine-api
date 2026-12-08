package com.akine.assistant.domain;

/** Con que modelo responde el asistente de un centro. */
public enum EleccionDeProveedor {
	/** El que configura el despliegue ({@code akine.asistente.agente.proveedor}); hoy, Qwen local. */
	SERVIDOR,
	/** Claude, con la clave de API de Anthropic del centro. Si no responde, el del servidor. */
	CLAUDE
}
