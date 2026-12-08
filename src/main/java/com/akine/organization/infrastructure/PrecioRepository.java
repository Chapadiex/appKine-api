package com.akine.organization.infrastructure;

import com.akine.organization.domain.CombinacionDeServicios;
import com.akine.organization.domain.ConceptoDePrecio;
import com.akine.organization.domain.DescuentoPorMeses;
import com.akine.organization.domain.Precio;
import com.akine.organization.domain.TipoDeCambio;
import com.akine.organization.domain.port.PrecioRepositoryPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Acceso a {@code precio}, {@code descuento_por_meses} y {@code tipo_de_cambio}, propiedad del
 * modulo {@code organization}. Tablas globales, sin {@code organization_id} (ADR-0023).
 */
@Repository
class PrecioRepository implements PrecioRepositoryPort {

	/** Clave del advisory lock de cargas de precios (constante arbitraria, unica en el sistema). */
	private static final long CLAVE_DE_CARGA = 5_501_001L;

	/** Clave del advisory lock de cargas de tipo de cambio. */
	private static final long CLAVE_DE_TIPO_DE_CAMBIO = 5_501_002L;

	private final JdbcClient jdbc;

	PrecioRepository(JdbcTemplate jdbcTemplate) {
		this.jdbc = JdbcClient.create(jdbcTemplate);
	}

	@Override
	public List<Precio> preciosVigentes(Instant instante) {
		return jdbc.sql("""
						SELECT DISTINCT ON (concepto, codigo, servicios)
						       concepto, codigo, servicios, monto_mensual, vigente_desde
						FROM precio
						WHERE vigente_desde <= :instante
						ORDER BY concepto, codigo, servicios, vigente_desde DESC""")
				.param("instante", Timestamp.from(instante))
				.query((rs, i) -> precio(rs))
				.list();
	}

	@Override
	public List<DescuentoPorMeses> escalonesVigentes(Instant instante) {
		return jdbc.sql("""
						SELECT meses_desde, porcentaje, vigente_desde
						FROM descuento_por_meses
						WHERE vigente_desde = (SELECT max(vigente_desde) FROM descuento_por_meses
						                       WHERE vigente_desde <= :instante)
						ORDER BY meses_desde""")
				.param("instante", Timestamp.from(instante))
				.query((rs, i) -> escalon(rs))
				.list();
	}

	@Override
	public void insertarTanda(List<Precio> precios, List<DescuentoPorMeses> escalones, long cargadoPor) {
		for (Precio p : precios) {
			jdbc.sql("""
							INSERT INTO precio (concepto, codigo, servicios, monto_mensual, vigente_desde, cargado_por)
							VALUES (:concepto, :codigo, :servicios, :monto, :desde, :por)""")
					.param("concepto", p.concepto().name())
					.param("codigo", p.codigo())
					.param("servicios", p.servicios() == null ? null : p.servicios().name(), Types.VARCHAR)
					.param("monto", p.montoMensual())
					.param("desde", Timestamp.from(p.vigenteDesde()))
					.param("por", cargadoPor)
					.update();
		}
		for (DescuentoPorMeses e : escalones) {
			jdbc.sql("""
							INSERT INTO descuento_por_meses (meses_desde, porcentaje, vigente_desde, cargado_por)
							VALUES (:meses, :porcentaje, :desde, :por)""")
					.param("meses", e.mesesDesde())
					.param("porcentaje", e.porcentaje())
					.param("desde", Timestamp.from(e.vigenteDesde()))
					.param("por", cargadoPor)
					.update();
		}
	}

	@Override
	public void bloquearCargas() {
		// Una sola tanda a la vez: serializa las cargas concurrentes hasta el fin de la transaccion.
		bloquear(CLAVE_DE_CARGA);
	}

	@Override
	public boolean existeVigenteDesde(Instant vigenteDesde) {
		return jdbc.sql("""
						SELECT EXISTS (SELECT 1 FROM precio WHERE vigente_desde = :desde)
						    OR EXISTS (SELECT 1 FROM descuento_por_meses WHERE vigente_desde = :desde)""")
				.param("desde", Timestamp.from(vigenteDesde))
				.query(Boolean.class)
				.single();
	}

	@Override
	public List<Precio> historialDePrecios() {
		return jdbc.sql("""
						SELECT concepto, codigo, servicios, monto_mensual, vigente_desde
						FROM precio
						ORDER BY vigente_desde DESC, concepto DESC, codigo, servicios""")
				.query((rs, i) -> precio(rs))
				.list();
	}

	@Override
	public List<DescuentoPorMeses> historialDeEscalones() {
		return jdbc.sql("""
						SELECT meses_desde, porcentaje, vigente_desde
						FROM descuento_por_meses
						ORDER BY vigente_desde DESC, meses_desde""")
				.query((rs, i) -> escalon(rs))
				.list();
	}

	@Override
	public Optional<TipoDeCambio> tipoDeCambioVigente(Instant instante) {
		return jdbc.sql("""
						SELECT ars_por_usd, vigente_desde, cargado_por, origen
						FROM tipo_de_cambio
						WHERE vigente_desde <= :instante
						ORDER BY vigente_desde DESC
						LIMIT 1""")
				.param("instante", Timestamp.from(instante))
				.query((rs, i) -> tipoDeCambio(rs))
				.optional();
	}

	@Override
	public void insertarTipoDeCambio(TipoDeCambio tipoDeCambio) {
		jdbc.sql("""
						INSERT INTO tipo_de_cambio (ars_por_usd, vigente_desde, cargado_por, origen)
						VALUES (:ars, :desde, :por, :origen)""")
				.param("ars", tipoDeCambio.arsPorUsd())
				.param("desde", Timestamp.from(tipoDeCambio.vigenteDesde()))
				.param("por", tipoDeCambio.cargadoPor(), Types.BIGINT)
				.param("origen", tipoDeCambio.origen().name())
				.update();
	}

	@Override
	public void bloquearCargasDeTipoDeCambio() {
		bloquear(CLAVE_DE_TIPO_DE_CAMBIO);
	}

	@Override
	public boolean existeTipoDeCambioDesde(Instant vigenteDesde) {
		return jdbc.sql("SELECT EXISTS (SELECT 1 FROM tipo_de_cambio WHERE vigente_desde = :desde)")
				.param("desde", Timestamp.from(vigenteDesde))
				.query(Boolean.class)
				.single();
	}

	@Override
	public List<TipoDeCambio> historialDeTiposDeCambio() {
		return jdbc.sql("""
						SELECT ars_por_usd, vigente_desde, cargado_por, origen
						FROM tipo_de_cambio
						ORDER BY vigente_desde DESC""")
				.query((rs, i) -> tipoDeCambio(rs))
				.list();
	}

	private void bloquear(long clave) {
		jdbc.sql("SELECT pg_advisory_xact_lock(:clave)").param("clave", clave).query().singleRow();
	}

	private static Precio precio(ResultSet rs) throws SQLException {
		String servicios = rs.getString("servicios");
		return new Precio(ConceptoDePrecio.valueOf(rs.getString("concepto")), rs.getString("codigo"),
				servicios == null ? null : CombinacionDeServicios.valueOf(servicios),
				rs.getBigDecimal("monto_mensual"), rs.getTimestamp("vigente_desde").toInstant());
	}

	private static DescuentoPorMeses escalon(ResultSet rs) throws SQLException {
		return new DescuentoPorMeses(rs.getInt("meses_desde"), rs.getBigDecimal("porcentaje"),
				rs.getTimestamp("vigente_desde").toInstant());
	}

	private static TipoDeCambio tipoDeCambio(ResultSet rs) throws SQLException {
		return new TipoDeCambio(rs.getBigDecimal("ars_por_usd"), rs.getTimestamp("vigente_desde").toInstant(),
				rs.getObject("cargado_por", Long.class), TipoDeCambio.Origen.valueOf(rs.getString("origen")));
	}
}
