package com.akine.portal.domain.exception;

/** Lo pedido no existe, o es de otro tenant o de otra persona: 404. */
public class PortalNoEncontradoException extends RuntimeException {

	public PortalNoEncontradoException(String message) {
		super(message);
	}
}
