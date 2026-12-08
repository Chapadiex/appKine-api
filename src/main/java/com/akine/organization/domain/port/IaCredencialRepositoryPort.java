package com.akine.organization.domain.port;

import com.akine.organization.domain.IaCredencial;

import java.time.Instant;
import java.util.Optional;

/**
 * {@code ia_credencial_del_centro}. La clave se cifra y se descifra adentro: aca viaja en claro, y una que no
 * se puede descifrar (cambio la clave del despliegue) llega como {@code null}.
 */
public interface IaCredencialRepositoryPort {

	Optional<IaCredencial> buscar(long organizationId);

	/**
	 * Guarda o reemplaza la credencial del centro, de cualquiera de los dos origenes. La version cambia siempre.
	 *
	 * @param workspaceId solo de plataforma; con origen CENTRO debe ser {@code null}
	 * @param modelo      solo de plataforma; con origen CENTRO debe ser {@code null}
	 */
	void guardar(long organizationId, IaCredencial.Origen origen, String clave, Long cargadaPor, Instant ahora,
			String workspaceId, String modelo);

	/** Borra la credencial si es del origen dado; devuelve si habia una. */
	boolean borrar(long organizationId, IaCredencial.Origen origen);

	/** Id de la API key en Anthropic de la credencial del centro, si se conoce (solo plataforma con Admin API). */
	Optional<String> apiKeyIdDe(long organizationId);

	/** Registra el id de la API key de la credencial ya guardada (origen PLATAFORMA). */
	void fijarApiKeyId(long organizationId, String apiKeyId);

	/** Cambia solo el modelo de la credencial de plataforma; devuelve si habia una. La version cambia. */
	boolean cambiarModelo(long organizationId, String modelo);

	/** De los centros dados, los que tienen cargada una credencial de origen plataforma (una consulta por pagina). */
	java.util.Set<Long> conCredencialDePlataforma(java.util.Collection<Long> organizationIds);

	/** El modelo que la plataforma eligio para el centro, haya o no clave cargada ({@code ia_modelo_del_centro}). */
	Optional<String> modeloElegido(long organizationId);

	/** Guarda o reemplaza el modelo elegido. */
	void elegirModelo(long organizationId, String modelo, Long elegidoPor, Instant ahora);
}
