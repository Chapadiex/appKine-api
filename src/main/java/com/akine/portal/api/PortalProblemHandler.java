package com.akine.portal.api;

import com.akine.platform.spi.problem.ProblemType;
import com.akine.portal.domain.exception.PortalDatosInvalidosException;
import com.akine.portal.domain.exception.PortalNoEncontradoException;
import com.akine.portal.domain.exception.ReglaDelPortalException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Los problemas del modulo {@code portal}. Nunca en {@code GlobalExceptionHandler}. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class PortalProblemHandler {

	@ExceptionHandler(PortalNoEncontradoException.class)
	public ProblemDetail noEncontrado(PortalNoEncontradoException e) {
		return problema(HttpStatus.NOT_FOUND, ProblemType.NOT_FOUND, "No encontrado", e.getMessage());
	}

	@ExceptionHandler(PortalDatosInvalidosException.class)
	public ProblemDetail datosInvalidos(PortalDatosInvalidosException e) {
		return problema(HttpStatus.BAD_REQUEST, ProblemType.VALIDATION_ERROR, "Datos invalidos", e.getMessage());
	}

	@ExceptionHandler(ReglaDelPortalException.class)
	public ProblemDetail regla(ReglaDelPortalException e) {
		return problema(HttpStatus.valueOf(e.status()), e.tipo(), e.titulo(), e.getMessage());
	}

	private static ProblemDetail problema(HttpStatus status, ProblemType type, String title, String detail) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
		problem.setType(type.uri());
		problem.setTitle(title);
		return problem;
	}
}
