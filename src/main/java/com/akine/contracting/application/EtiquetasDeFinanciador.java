package com.akine.contracting.application;

import com.akine.contracting.domain.FinanciadorCatalogo;
import com.akine.contracting.domain.PlanCatalogo;
import com.akine.platform.spi.listado.TextoDeBusqueda;

import java.util.Map;

/**
 * Las etiquetas con que la pantalla de financiadores muestra Tipo y Estado, y los textos de relleno
 * de las celdas vacias (las mismas de {@code etiquetas-de-contracting.ts} y de
 * {@code financiadores-page.html}), para que la busqueda por texto encuentre lo que se ve.
 */
final class EtiquetasDeFinanciador {

	static final Map<String, String> TIPO = Map.of(
			"OBRA_SOCIAL", "Obra social",
			"PREPAGA", "Prepaga",
			"ART", "ART",
			"MUTUAL", "Mutual",
			"ORGANISMO_PUBLICO", "Organismo público",
			"OTRO", "Otro");

	static final String ACTIVO = "Activo";
	static final String DADO_DE_BAJA = "Dado de baja";
	static final String DEL_CATALOGO = "Del catálogo";
	static final String SIN_CUIT = "Sin CUIT";
	static final String SIN_EMAIL = "Sin email";
	static final String SIN_TELEFONO = "Sin teléfono";
	static final String SIN_FIN = "sin fin";

	private EtiquetasDeFinanciador() {
	}

	/** {@code true} si {@code q} esta contenido en alguna etiqueta o texto de relleno. */
	static boolean coincideConAlgunaEtiqueta(String q) {
		return TextoDeBusqueda.hay(q)
				&& (TIPO.values().stream().anyMatch(e -> TextoDeBusqueda.contiene(e, q))
						|| TextoDeBusqueda.algunoContiene(q, ACTIVO, DADO_DE_BAJA, DEL_CATALOGO,
								SIN_CUIT, SIN_EMAIL, SIN_TELEFONO, SIN_FIN));
	}

	/** Si la fila se encuentra por lo que muestra la tabla. */
	static boolean coincide(FinanciadorView v, String q) {
		boolean baja = "INACTIVO".equals(v.estado());
		return TextoDeBusqueda.algunoContiene(q,
				v.nombre(), v.codigo(), v.cuit(), v.observaciones(), v.emailContacto(),
				v.telefonoContacto(), TIPO.get(v.tipo()), baja ? DADO_DE_BAJA : ACTIVO,
				baja ? v.deactivationReason() : null,
				v.catalogoId() != null ? DEL_CATALOGO : null,
				esVacio(v.cuit()) ? SIN_CUIT : null,
				esVacio(v.emailContacto()) ? SIN_EMAIL : null,
				esVacio(v.telefonoContacto()) ? SIN_TELEFONO : null);
	}

	/**
	 * Lo mismo para una ficha del catalogo global de la plataforma: financiador y sus planes
	 * (nombre, codigo, vigencia, estado y motivo de baja).
	 */
	static boolean coincideCatalogo(
			FinanciadorCatalogo f, java.util.List<PlanCatalogo> planes, String q) {
		boolean baja = !f.isActive();
		if (TextoDeBusqueda.algunoContiene(q,
				f.getNombre(), f.getCodigo(), f.getCuit(), TIPO.get(f.getTipo().name()),
				baja ? DADO_DE_BAJA : ACTIVO, f.getDeactivationReason(),
				esVacio(f.getCuit()) ? SIN_CUIT : null)) {
			return true;
		}
		return planes.stream().anyMatch(p -> TextoDeBusqueda.algunoContiene(q,
				p.getNombre(), p.getCodigo(), p.isActive() ? ACTIVO : DADO_DE_BAJA,
				p.getDeactivationReason(),
				p.getVigenciaDesde() == null ? null : p.getVigenciaDesde().toString(),
				p.getVigenciaHasta() == null ? SIN_FIN : p.getVigenciaHasta().toString()));
	}

	private static boolean esVacio(String valor) {
		return valor == null || valor.isBlank();
	}
}
