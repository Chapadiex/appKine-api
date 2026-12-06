package com.akine.assistant.domain.port;

import com.akine.assistant.domain.EleccionDeProveedor;
import com.akine.assistant.domain.ProveedorDelCentro;

import java.time.Instant;
import java.util.Optional;

/**
 * {@code asistente_proveedor_del_centro}. La clave se cifra y se descifra adentro: aca viaja en claro, y
 * una que no se puede descifrar (cambio la clave del despliegue) llega como {@code null}.
 */
public interface ProveedoresDeLosCentros {

	Optional<ProveedorDelCentro> buscar(long organizationId);

	/** Guarda o reemplaza la clave de Anthropic del centro. No cambia la eleccion. */
	void guardarClave(long organizationId, String clave, long cuentaId, Instant ahora);

	/** Borra la clave y vuelve al modelo del servidor. */
	void borrarClave(long organizationId, Instant ahora);

	/** Cambia el modelo elegido. CLAUDE exige una clave guardada (lo rechaza la base). */
	void elegir(long organizationId, EleccionDeProveedor eleccion, Instant ahora);
}
