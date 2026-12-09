package com.akine.organization.application;

/**
 * Si un slug se puede pedir para un centro nuevo.
 *
 * @param slug   el slug ya normalizado (lo que la pantalla tiene que mostrar)
 * @param motivo por que si o por que no
 */
public record DisponibilidadDeSlug(String slug, Motivo motivo) {

	public enum Motivo { LIBRE, OCUPADO, RESERVADO, INVALIDO }

	public boolean disponible() {
		return motivo == Motivo.LIBRE;
	}
}
