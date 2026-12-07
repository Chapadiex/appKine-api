package com.akine.assistant.spi;

import java.util.List;

/** Identidades del padrón de un tenant, también dadas de baja, para controlar texto generado. */
public interface NombresDePersonasDeOrganizacion {
	record Persona(long id, String nombre, String apellido, boolean activa, boolean pacienteActivo) {}
	List<Persona> personas(long organizationId);
}
