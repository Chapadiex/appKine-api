package com.akine.organization.infrastructure;

import com.akine.organization.domain.IaCredencial;
import com.akine.organization.domain.port.IaCredencialRepositoryPort;
import com.akine.platform.spi.cifrado.CifradorDeSecretos;
import com.akine.platform.spi.cifrado.FabricaDeCifradores;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;

/**
 * {@code ia_credencial_del_centro} por JDBC. La clave se cifra con la organizacion como dato asociado: un
 * cifrado copiado a la fila de otro centro no se descifra.
 *
 * <p>El proposito y el dato asociado son los de V87 ({@code asistente_proveedor_del_centro}) y no se
 * cambian: V88 copia el cifrado tal cual y las claves que ya estaban cargadas tienen que seguir
 * descifrandose.
 *
 * <p>El cifrador no es un bean: es propio de este repositorio, y no se confunde con el de Telegram. Cifra con
 * {@code AKINE_IA_CLAVE}; sin ella, con el secreto del JWT, que todo despliegue ya tiene (con aviso: rotar el
 * JWT obligaria a volver a cargar las claves). Sin ninguna, se niega a guardar una clave.
 */
@Repository
class IaCredencialRepository implements IaCredencialRepositoryPort {

	static final String PROPOSITO = "akine-asistente-clave-anthropic";
	private static final Logger log = LoggerFactory.getLogger(IaCredencialRepository.class);

	private final JdbcTemplate jdbc;
	private final CifradorDeSecretos cifrador;

	@Autowired
	IaCredencialRepository(JdbcTemplate jdbc, FabricaDeCifradores cifradores,
			@Value("${akine.asistente.clave-cifrado:}") String clavePropia,
			@Value("${akine.security.jwt.secret:}") String secretoJwt) {
		this(jdbc, cifradorDe(cifradores, clavePropia, secretoJwt));
	}

	IaCredencialRepository(JdbcTemplate jdbc, CifradorDeSecretos cifrador) {
		this.jdbc = jdbc;
		this.cifrador = cifrador;
	}

	private static CifradorDeSecretos cifradorDe(FabricaDeCifradores cifradores, String clavePropia, String secretoJwt) {
		if (clavePropia != null && !clavePropia.isBlank()) {
			return cifradores.para(clavePropia, PROPOSITO);
		}
		if (secretoJwt != null && !secretoJwt.isBlank()) {
			log.warn("Sin AKINE_IA_CLAVE: las claves de Anthropic de los centros se cifran con el secreto del JWT");
			return cifradores.para(secretoJwt, PROPOSITO);
		}
		return cifradores.inutilizable();
	}

	@Override
	public Optional<IaCredencial> buscar(long organizationId) {
		return jdbc.query("""
				SELECT origen, proveedor, clave_cifrada, clave_ultimos4, cargada_por, cargada_en, workspace_id, modelo,
				       version
				FROM ia_credencial_del_centro WHERE organization_id = ?""",
				(rs, n) -> {
					long cargadaPor = rs.getLong("cargada_por");
					boolean sinCargadaPor = rs.wasNull();
					return new IaCredencial(organizationId, IaCredencial.Origen.valueOf(rs.getString("origen")),
							rs.getString("proveedor"), descifrar(organizationId, rs.getString("clave_cifrada")),
							rs.getString("clave_ultimos4"), sinCargadaPor ? null : cargadaPor,
							rs.getTimestamp("cargada_en").toInstant(), rs.getString("workspace_id"),
							rs.getString("modelo"), rs.getLong("version"));
				}, organizationId).stream().findFirst();
	}

	/** Una clave que no se descifra (cambio la clave del despliegue) cuenta como sin clave utilizable. */
	private String descifrar(long organizationId, String guardada) {
		try {
			return cifrador.descifrar(guardada, asociado(organizationId));
		}
		catch (IllegalArgumentException | IllegalStateException e) {
			log.warn("IA: la clave de Anthropic del centro {} no se puede descifrar; hay que volver a cargarla",
					organizationId);
			return null;
		}
	}

	@Override
	public void guardar(long organizationId, IaCredencial.Origen origen, String clave, Long cargadaPor, Instant ahora,
			String workspaceId, String modelo) {
		if (origen == IaCredencial.Origen.CENTRO && (workspaceId != null || modelo != null)) {
			throw new IllegalArgumentException("Workspace y modelo son de la credencial de plataforma");
		}
		Timestamp momento = Timestamp.from(ahora);
		jdbc.update("""
				INSERT INTO ia_credencial_del_centro (organization_id, origen, proveedor, clave_cifrada, clave_ultimos4,
				                                      cargada_por, cargada_en, workspace_id, modelo, creado_en,
				                                      actualizado_en)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
				ON CONFLICT (organization_id) DO UPDATE SET
				    origen = EXCLUDED.origen,
				    clave_cifrada = EXCLUDED.clave_cifrada,
				    clave_ultimos4 = EXCLUDED.clave_ultimos4,
				    cargada_por = EXCLUDED.cargada_por,
				    cargada_en = EXCLUDED.cargada_en,
				    workspace_id = EXCLUDED.workspace_id,
				    modelo = EXCLUDED.modelo,
				    api_key_id = NULL,
				    version = nextval('ia_credencial_del_centro_version_seq'),
				    actualizado_en = EXCLUDED.actualizado_en""",
				organizationId, origen.name(), IaCredencial.ANTHROPIC, cifrador.cifrar(clave, asociado(organizationId)), IaCredencial.ultimos4(clave),
				cargadaPor, momento, workspaceId, modelo, momento, momento);
	}

	@Override
	public boolean borrar(long organizationId, IaCredencial.Origen origen) {
		return jdbc.update("DELETE FROM ia_credencial_del_centro WHERE organization_id = ? AND origen = ?",
				organizationId, origen.name()) > 0;
	}

	@Override
	public java.util.Set<Long> conCredencialDePlataforma(java.util.Collection<Long> organizationIds) {
		if (organizationIds.isEmpty()) {
			return java.util.Set.of();
		}
		return new java.util.HashSet<>(jdbc.queryForList(
				"SELECT organization_id FROM ia_credencial_del_centro WHERE origen = 'PLATAFORMA' AND organization_id = ANY (?)",
				Long.class, (Object) organizationIds.toArray(Long[]::new)));
	}

	@Override
	public Optional<String> apiKeyIdDe(long organizationId) {
		return jdbc.query("SELECT api_key_id FROM ia_credencial_del_centro WHERE organization_id = ?",
				(rs, n) -> rs.getString(1), organizationId).stream().filter(java.util.Objects::nonNull).findFirst();
	}

	@Override
	public void fijarApiKeyId(long organizationId, String apiKeyId) {
		jdbc.update("UPDATE ia_credencial_del_centro SET api_key_id = ? WHERE organization_id = ? AND origen = 'PLATAFORMA'",
				apiKeyId, organizationId);
	}

	@Override
	public boolean cambiarModelo(long organizationId, String modelo) {
		return jdbc.update("""
				UPDATE ia_credencial_del_centro SET modelo = ?, version = nextval('ia_credencial_del_centro_version_seq'),
				       actualizado_en = now() WHERE organization_id = ? AND origen = 'PLATAFORMA'""",
				modelo, organizationId) > 0;
	}

	@Override
	public Optional<String> modeloElegido(long organizationId) {
		return jdbc.queryForList("SELECT modelo FROM ia_modelo_del_centro WHERE organization_id = ?", String.class,
				organizationId).stream().findFirst();
	}

	@Override
	public void elegirModelo(long organizationId, String modelo, Long elegidoPor, Instant ahora) {
		jdbc.update("""
				INSERT INTO ia_modelo_del_centro (organization_id, modelo, elegido_por, elegido_en)
				VALUES (?, ?, ?, ?)
				ON CONFLICT (organization_id) DO UPDATE SET modelo = EXCLUDED.modelo,
				    elegido_por = EXCLUDED.elegido_por, elegido_en = EXCLUDED.elegido_en""",
				organizationId, modelo, elegidoPor, Timestamp.from(ahora));
	}

	/** Conserva el nombre de la tabla de V87: asi se cifraron las claves que ya estaban cargadas. */
	private static String asociado(long organizationId) {
		return "asistente_proveedor_del_centro:" + organizationId;
	}
}
