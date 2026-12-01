package com.akine.identity.application;

/**
 * @param numeroDocumento solo para invitaciones de paciente: tiene que coincidir con el padron
 */
public record InvitacionAceptacionCommand(
		String token,
		String nombre,
		String apellido,
		String password,
		Boolean aceptaTerminos,
		String versionTerminos,
		PerfilDeInvitacion perfil,
		String numeroDocumento) {

	public InvitacionAceptacionCommand(String token, String nombre, String apellido, String password,
			Boolean aceptaTerminos, String versionTerminos, PerfilDeInvitacion perfil) {
		this(token, nombre, apellido, password, aceptaTerminos, versionTerminos, perfil, null);
	}

	public InvitacionAceptacionCommand(String token, String nombre, String apellido, String password,
			Boolean aceptaTerminos, String versionTerminos) {
		this(token, nombre, apellido, password, aceptaTerminos, versionTerminos, null, null);
	}

	public InvitacionAceptacionCommand(
			String token, String nombre, String apellido, String password) {
		this(token, nombre, apellido, password, null, null, null, null);
	}
}
