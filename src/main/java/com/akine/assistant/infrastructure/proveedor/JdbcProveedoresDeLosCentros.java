package com.akine.assistant.infrastructure.proveedor;

import com.akine.assistant.domain.EleccionDeProveedor;
import com.akine.assistant.domain.ProveedorDelCentro;
import com.akine.assistant.domain.port.ProveedoresDeLosCentros;
import com.akine.assistant.infrastructure.telegram.CifradorDeTokens;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;

/**
 * {@code asistente_proveedor_del_centro} por JDBC. La clave se cifra con la organizacion como dato
 * asociado: un cifrado copiado a la fila de otro centro no se descifra.
 */
class JdbcProveedoresDeLosCentros implements ProveedoresDeLosCentros {

	private static final Logger log = LoggerFactory.getLogger(JdbcProveedoresDeLosCentros.class);

	private final JdbcTemplate jdbc;
	private final CifradorDeTokens cifrador;

	JdbcProveedoresDeLosCentros(JdbcTemplate jdbc, CifradorDeTokens cifrador) {
		this.jdbc = jdbc;
		this.cifrador = cifrador;
	}

	@Override
	public Optional<ProveedorDelCentro> buscar(long organizationId) {
		return jdbc.query("""
				SELECT eleccion, clave_anthropic_cifrada, clave_ultimos4, clave_cargada_por, clave_cargada_en, version
				FROM asistente_proveedor_del_centro WHERE organization_id = ?""",
				(rs, n) -> {
					Timestamp cargada = rs.getTimestamp("clave_cargada_en");
					long cargadaPor = rs.getLong("clave_cargada_por");
					return new ProveedorDelCentro(organizationId, EleccionDeProveedor.valueOf(rs.getString("eleccion")),
							descifrar(organizationId, rs.getString("clave_anthropic_cifrada")),
							rs.getString("clave_ultimos4"), rs.wasNull() ? null : cargadaPor,
							cargada == null ? null : cargada.toInstant(), rs.getLong("version"));
				}, organizationId).stream().findFirst();
	}

	/** Una clave que no se descifra (cambio la clave del despliegue) cuenta como sin clave utilizable. */
	private String descifrar(long organizationId, String guardada) {
		if (guardada == null) {
			return null;
		}
		try {
			return cifrador.descifrar(guardada, asociado(organizationId));
		}
		catch (IllegalArgumentException | IllegalStateException e) {
			log.warn("Asistente: la clave de Anthropic del centro {} no se puede descifrar; hay que volver a cargarla",
					organizationId);
			return null;
		}
	}

	@Override
	public void guardarClave(long organizationId, String clave, long cuentaId, Instant ahora) {
		Timestamp momento = Timestamp.from(ahora);
		jdbc.update("""
				INSERT INTO asistente_proveedor_del_centro (organization_id, eleccion, clave_anthropic_cifrada,
				                                            clave_ultimos4, clave_cargada_por, clave_cargada_en,
				                                            version, creado_en, actualizado_en)
				VALUES (?, 'SERVIDOR', ?, ?, ?, ?, 0, ?, ?)
				ON CONFLICT (organization_id) DO UPDATE SET
				    clave_anthropic_cifrada = EXCLUDED.clave_anthropic_cifrada,
				    clave_ultimos4 = EXCLUDED.clave_ultimos4,
				    clave_cargada_por = EXCLUDED.clave_cargada_por,
				    clave_cargada_en = EXCLUDED.clave_cargada_en,
				    version = asistente_proveedor_del_centro.version + 1,
				    actualizado_en = EXCLUDED.actualizado_en""",
				organizationId, cifrador.cifrar(clave, asociado(organizationId)), ultimos4(clave), cuentaId, momento,
				momento, momento);
	}

	@Override
	public void borrarClave(long organizationId, Instant ahora) {
		jdbc.update("""
				UPDATE asistente_proveedor_del_centro
				SET eleccion = 'SERVIDOR', clave_anthropic_cifrada = NULL, clave_ultimos4 = NULL,
				    clave_cargada_por = NULL, clave_cargada_en = NULL, version = version + 1, actualizado_en = ?
				WHERE organization_id = ?""", Timestamp.from(ahora), organizationId);
	}

	/**
	 * UPDATE primero: PostgreSQL evalua los CHECK sobre la fila propuesta de un INSERT antes de resolver el
	 * ON CONFLICT, asi que un upsert con CLAUDE fallaria aunque la fila ya tenga clave. Sin fila, se
	 * inserta (con CLAUDE lo rechaza el CHECK, que es lo que corresponde: no hay clave).
	 */
	@Override
	public void elegir(long organizationId, EleccionDeProveedor eleccion, Instant ahora) {
		Timestamp momento = Timestamp.from(ahora);
		int actualizadas = jdbc.update("""
				UPDATE asistente_proveedor_del_centro SET eleccion = ?, version = version + 1, actualizado_en = ?
				WHERE organization_id = ?""", eleccion.name(), momento, organizationId);
		if (actualizadas == 0) {
			jdbc.update("""
					INSERT INTO asistente_proveedor_del_centro (organization_id, eleccion, version, creado_en,
					                                            actualizado_en)
					VALUES (?, ?, 0, ?, ?)
					ON CONFLICT (organization_id) DO UPDATE SET
					    eleccion = EXCLUDED.eleccion,
					    version = asistente_proveedor_del_centro.version + 1,
					    actualizado_en = EXCLUDED.actualizado_en""",
					organizationId, eleccion.name(), momento, momento);
		}
	}

	private static String asociado(long organizationId) {
		return "asistente_proveedor_del_centro:" + organizationId;
	}

	static String ultimos4(String clave) {
		return clave.substring(Math.max(0, clave.length() - 4));
	}
}
