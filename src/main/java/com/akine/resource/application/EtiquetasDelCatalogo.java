package com.akine.resource.application;

import com.akine.platform.spi.listado.TextoDeBusqueda;

/**
 * Las etiquetas con que la pantalla del catalogo muestra "De quien es" y "Estado" (las mismas de
 * {@code etiquetaDeAlcance} en {@code tipos-de-catalogo.ts} y de la columna Estado de
 * {@code catalogos-page.html}), para que la busqueda por texto encuentre lo que se ve.
 *
 * <p>El estado depende de la hora (vigente o sin vigencia hoy), asi que se compara contra la vista
 * ya armada con {@code ahora} y no en SQL.
 */
final class EtiquetasDelCatalogo {

	static final String DE_LA_PLATAFORMA = "De la plataforma";
	static final String DE_ESTE_CENTRO = "De este centro";
	static final String DADO_DE_BAJA = "Dado de baja";
	static final String ACTIVO_Y_VIGENTE = "Activo y vigente";
	static final String ACTIVO_SIN_VIGENCIA = "Activo, sin vigencia hoy";

	private EtiquetasDelCatalogo() {
	}

	/** {@code true} si {@code q} esta contenido en alguna etiqueta de dueno o de estado. */
	static boolean coincideConAlgunaEtiqueta(String q) {
		return TextoDeBusqueda.algunoContiene(q, DE_LA_PLATAFORMA, DE_ESTE_CENTRO, DADO_DE_BAJA,
				ACTIVO_Y_VIGENTE, ACTIVO_SIN_VIGENCIA)
				&& TextoDeBusqueda.hay(q);
	}

	/**
	 * Si la fila se encuentra por lo que muestra la tabla: nombre, codigo, descripcion, dueno,
	 * estado y motivo de baja.
	 */
	static boolean coincide(CatalogoConceptoView v, String q) {
		return TextoDeBusqueda.algunoContiene(q,
				v.name(), v.codigo(), v.descripcion(), etiquetaDeAlcance(v), etiquetaDeEstado(v),
				v.deactivationReason());
	}

	static String etiquetaDeAlcance(CatalogoConceptoView v) {
		return v.organizationId() == null ? DE_LA_PLATAFORMA : DE_ESTE_CENTRO;
	}

	static String etiquetaDeEstado(CatalogoConceptoView v) {
		if ("INACTIVO".equals(v.estado())) {
			return DADO_DE_BAJA;
		}
		return v.vigente() ? ACTIVO_Y_VIGENTE : ACTIVO_SIN_VIGENCIA;
	}
}
