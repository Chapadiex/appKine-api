package com.akine.organization.spi;

import com.akine.platform.spi.modelo.ModeloSinServicioException;

/**
 * El centro con IA integrada llego al cupo mensual de IA (503 {@code ia-cupo-agotado}): la llamada a Claude no se
 * hace y la IA del centro queda detenida hasta el mes siguiente (o hasta que la plataforma suba el cupo).
 * Lanzada por {@link IaDelCentro#resolver}: es el punto unico por el que pasa toda funcion de IA antes de llamar.
 */
public class IaCupoAgotadoException extends RuntimeException {

	public static final String MENSAJE_AL_USUARIO = ModeloSinServicioException.MENSAJE_CUPO_AGOTADO;

	private final long organizationId;

	public IaCupoAgotadoException(long organizationId) {
		super(MENSAJE_AL_USUARIO);
		this.organizationId = organizationId;
	}

	public long organizationId() {
		return organizationId;
	}
}
