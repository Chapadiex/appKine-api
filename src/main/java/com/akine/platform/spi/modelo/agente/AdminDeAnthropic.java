package com.akine.platform.spi.modelo.agente;

import java.util.List;

/**
 * La Admin API de Anthropic ({@code /v1/organizations/...}), con la clave de administracion de la plataforma
 * ({@code AKINE_ANTHROPIC_ADMIN_KEY}). Es <b>opcional</b>: sin la variable, {@link #configurada()} es
 * {@code false} y cada operacion lanza {@link AdminDeAnthropicException} con motivo {@code NO_CONFIGURADA}; la
 * plataforma trabaja en modo manual.
 *
 * <p>Lo que la Admin API permite y lo que no: crea workspaces, lista y archiva API keys, pero <b>no crea API
 * keys</b> (esas se crean en Claude Console). Plazos cortos, sin reintentos. Ninguna operacion devuelve ni
 * registra la clave de administracion ni la de un cliente.
 */
public interface AdminDeAnthropic {

	boolean configurada();

	/** {@code POST /v1/organizations/workspaces}. */
	WorkspaceDeAnthropic crearWorkspace(String nombre);

	/** {@code GET /v1/organizations/api_keys?workspace_id=...}: las claves activas del workspace. */
	List<ClaveDeWorkspace> listarClaves(String workspaceId);

	/** {@code POST /v1/organizations/api_keys/{id}} con {@code status = archived}. */
	void archivarClave(String apiKeyId);

	/**
	 * {@code GET /v1/organizations/analytics/cost} (header {@code anthropic-beta: analytics-usage-cost-2026-08-24}):
	 * el costo OFICIAL en dolares por workspace y por dia (UTC) entre {@code desde} y {@code hasta}. Sigue la
	 * paginacion de Anthropic. Solo lectura.
	 */
	List<CostoDiarioDeWorkspace> costoPorWorkspace(java.time.LocalDate desde, java.time.LocalDate hasta);

	/** Costo oficial de un workspace en un dia (dia UTC), en dolares. */
	record CostoDiarioDeWorkspace(String workspaceId, java.time.LocalDate dia, java.math.BigDecimal costoUsd) {
	}

	record WorkspaceDeAnthropic(String id, String nombre) {
	}

	/**
	 * @param pista {@code partial_key_hint} que devuelve Anthropic: el comienzo y el final de la clave, con el
	 *              medio enmascarado (por ejemplo {@code sk-ant-api03-R2D...igAA})
	 */
	record ClaveDeWorkspace(String id, String nombre, String pista, String estado) {
	}
}
