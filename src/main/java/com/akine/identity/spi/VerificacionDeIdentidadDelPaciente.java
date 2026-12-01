package com.akine.identity.spi;

/**
 * Confirma que quien acepta una invitacion de paciente es esa persona: el numero de documento
 * tiene que coincidir con el del padron. La implementa {@code portal}.
 *
 * <p>Existe porque el correo lo cargo recepcion y puede estar mal escrito: sin esto, un error de
 * tipeo le daria a un tercero acceso a los turnos y al tratamiento de otra persona.
 */
public interface VerificacionDeIdentidadDelPaciente {

	/**
	 * Cuenta el intento y lanza si no coincide. Corre en su propia transaccion y la confirma aun
	 * cuando lanza: el contador de intentos no se pierde. Al quinto intento fallido cancela la
	 * invitacion.
	 *
	 * @throws IdentidadDelPacienteNoVerificadaException si no coincide
	 */
	void verificar(long organizationId, long invitacionId, String numeroDocumento);

	/** Consulta pura, sin contar intentos: la usa la aceptacion como segunda barrera. */
	boolean coincide(long organizationId, long invitacionId, String numeroDocumento);
}
