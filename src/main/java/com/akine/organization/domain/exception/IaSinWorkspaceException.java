package com.akine.organization.domain.exception;

/** Falta (o ya existe) el workspace de Anthropic del centro con IA integrada (409 {@code conflict}). */
public class IaSinWorkspaceException extends RuntimeException {

	public IaSinWorkspaceException(String mensaje) {
		super(mensaje);
	}
}
