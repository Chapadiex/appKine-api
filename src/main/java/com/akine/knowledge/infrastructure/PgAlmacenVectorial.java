package com.akine.knowledge.infrastructure;

import com.akine.knowledge.domain.port.AlmacenVectorial;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Busqueda sobre PostgreSQL: vectores con pgvector y texto completo con {@code tsvector}.
 *
 * <h2>Vector</h2>
 *
 * <p>Coseno contra {@code libro_fragmento.vector} ({@code vector(768)}): el puntaje es
 * {@code 1 - distancia coseno}, el mismo numero que calculaba el recorrido en Java que reemplaza, asi
 * que los cortes ({@code min-score}) no cambian. El indice HNSW es aproximado; la consulta lo usa con
 * recorrido iterativo en orden estricto ({@code hnsw.iterative_scan = strict_order}): sin eso, el
 * filtro por organizacion y estado se aplica despues del indice y una organizacion chica podia
 * recibir menos de {@code k} fragmentos aunque los tuviera. El filtro de organizacion va siempre en
 * el {@code WHERE}: el indice propone candidatos, nunca decide que se devuelve.
 *
 * <h2>Palabras</h2>
 *
 * <p>Cada palabra de la consulta alcanza (semantica OR), entera y sin mayusculas ni tildes
 * ({@code akine_simple}, V10), y el orden es la relevancia de InnoDB (TF x IDF^2): el mismo modo de
 * lenguaje natural del FULLTEXT de MySQL que reemplaza. El puntaje es {@code s / (s + 1)}, en
 * {@code [0,1)}, en la misma escala que antes: el corte {@code min-score-palabras} no cambia.
 */
@Repository
public class PgAlmacenVectorial implements AlmacenVectorial {

	private static final Logger log = LoggerFactory.getLogger(PgAlmacenVectorial.class);

	/** Dimension de {@code libro_fragmento.vector}: la de multilingual-e5-base. */
	static final int DIMENSION = 768;

	/** Condiciones de un fragmento buscable; {@code f} es el fragmento y {@code l} su libro. */
	private static final String BUSCABLE = "l.organization_id = f.organization_id AND l.activo = true"
			+ " AND l.estado = 'LISTO' AND f.sospechoso = false";

	/** Piso de candidatos del indice por busqueda; el default de pgvector es 40. */
	private static final int EF_SEARCH_MINIMO = 100;

	private final JdbcTemplate jdbc;
	private final TransactionTemplate lectura;

	public PgAlmacenVectorial(JdbcTemplate jdbc, PlatformTransactionManager transactionManager) {
		this.jdbc = jdbc;
		this.lectura = new TransactionTemplate(transactionManager);
		this.lectura.setReadOnly(true);
	}

	@Override
	public boolean hayLibrosListos(long orgId) {
		return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM libro l"
				+ " WHERE l.organization_id = ? AND l.activo = true AND l.estado = 'LISTO')", Boolean.class, orgId));
	}

	// ---------------------------------------------------------------- vector

	@Override
	public List<Coincidencia> porVector(long orgId, String modelo, float[] consulta, int k) {
		if (consulta.length != DIMENSION) {
			log.warn("La consulta tiene {} dimensiones y la biblioteca guarda {}: no hay coincidencias por vector",
					consulta.length, DIMENSION);
			return List.of();
		}
		String vector = VectorPg.literal(consulta);
		// set_config(..., true) dura lo que la transaccion: no queda en la conexion del pool.
		List<Coincidencia> resultado = lectura.execute(estado -> {
			jdbc.queryForList("SELECT set_config('hnsw.iterative_scan', 'strict_order', true),"
					+ " set_config('hnsw.ef_search', ?, true)", String.valueOf(Math.max(EF_SEARCH_MINIMO, k)));
			return jdbc.query("SELECT f.id, 1 - (f.vector <=> CAST(? AS vector)) AS similitud"
							+ " FROM libro_fragmento f JOIN libro l ON l.id = f.libro_id"
							+ " WHERE f.organization_id = ? AND " + BUSCABLE
							+ " AND f.modelo_embeddings = ? AND f.vector IS NOT NULL"
							+ " ORDER BY f.vector <=> CAST(? AS vector), f.id LIMIT ?",
					(rs, n) -> new Coincidencia(rs.getLong(1), puntaje(rs.getDouble(2))),
					vector, orgId, modelo, vector, k);
		});
		return resultado == null ? List.of() : resultado;
	}

	// ---------------------------------------------------------------- palabras

	/** Sin filtro de modelo: alcanza tambien a los fragmentos todavia sin vector. */
	@Override
	public List<Coincidencia> porPalabras(long orgId, String consulta, int k) {
		String alguna = alMenosUna(consulta);
		if (alguna.isEmpty()) {
			return List.of();
		}
		// La relevancia de InnoDB FULLTEXT en modo de lenguaje natural, sobre los fragmentos buscables de
		// la organizacion: por cada palabra de la consulta que el fragmento nombra, TF x IDF^2, con
		// TF = veces que la nombra e IDF = log10(N / fragmentos que la nombran). Medido contra MySQL
		// con el set de evaluacion, da los mismos aciertos en el top-3 y el top-5; ts_rank_cd y una
		// suma simple de IDF perdian casos, y la politica de evidencia depende de esto: en
		// "epoc ejercicio" los fragmentos que nombran EPOC (rara) tienen que ganarle a los que solo
		// dicen "ejercicio".
		//
		// Las palabras que nombra mas de la mitad de los fragmentos ("como", "la") no entran salvo que la
		// consulta no tenga otras: aportan IDF^2 < 0,09 contra 4-9 de una rara, y sumaban miles de pares
		// que hacian la consulta 100 veces mas lenta. Es el papel de la lista de stopwords de InnoDB. Con
		// el filtro los aciertos son los mismos que en MySQL (top-3, top-5 y top-10 del set de evaluacion).
		// Cada CTE se materializa: los pesos se calculan una vez por palabra, no por fila candidata.
		return jdbc.query("WITH terminos AS MATERIALIZED ("
						+ "   SELECT DISTINCT lexeme, plainto_tsquery('simple', lexeme) AS q"
						+ "     FROM unnest(to_tsvector('akine_simple', ?))),"
						+ " buscables AS MATERIALIZED ("
						+ "   SELECT f.id, f.texto_tsv FROM libro_fragmento f JOIN libro l ON l.id = f.libro_id"
						+ "    WHERE f.organization_id = ? AND " + BUSCABLE + "),"
						+ " total AS MATERIALIZED (SELECT COUNT(*) AS n FROM buscables),"
						+ " frecuencia AS MATERIALIZED ("
						+ "   SELECT t.lexeme, t.q, COUNT(b.id) AS df"
						+ "     FROM terminos t LEFT JOIN buscables b ON b.texto_tsv @@ t.q GROUP BY t.lexeme, t.q),"
						+ " pesos AS MATERIALIZED ("
						+ "   SELECT f.lexeme, f.q, power(log(total.n::numeric / f.df), 2) AS idf2"
						+ "     FROM frecuencia f CROSS JOIN total"
						+ "    WHERE f.df > 0 AND (f.df * 2 <= total.n OR NOT EXISTS ("
						+ "          SELECT 1 FROM frecuencia g WHERE g.df > 0 AND g.df * 2 <= total.n)))"
						+ " SELECT b.id, SUM(tf.veces * p.idf2) AS relevancia"
						+ "   FROM buscables b JOIN pesos p ON b.texto_tsv @@ p.q"
						+ "   CROSS JOIN LATERAL (SELECT COALESCE(SUM(cardinality(u.positions)), 1) AS veces"
						+ "                         FROM unnest(b.texto_tsv) u WHERE u.lexeme = p.lexeme) tf"
						+ "  GROUP BY b.id"
						+ "  ORDER BY relevancia DESC, b.id LIMIT ?",
				(rs, n) -> {
					double s = rs.getDouble(2);
					return new Coincidencia(rs.getLong(1), puntaje(s / (s + 1)));
				}, alguna, orgId, k);
	}

	/**
	 * Las palabras de la consulta separadas por espacios, sin signos: el texto del usuario no llega a
	 * ninguna sintaxis de busqueda, solo a {@code to_tsvector}.
	 */
	static String alMenosUna(String consulta) {
		if (consulta == null) {
			return "";
		}
		return Arrays.stream(consulta.split("[^\\p{L}\\p{N}]+"))
				.filter(p -> !p.isBlank())
				.collect(Collectors.joining(" "));
	}

	// ---------------------------------------------------------------- textos

	@Override
	public List<FragmentoEncontrado> fragmentos(long orgId, List<Long> fragmentoIds) {
		if (fragmentoIds.isEmpty()) {
			return List.of();
		}
		List<Object> args = new ArrayList<>(fragmentoIds.size() + 1);
		args.add(orgId);
		args.addAll(fragmentoIds);
		String marcas = String.join(",", Collections.nCopies(fragmentoIds.size(), "?"));
		return jdbc.query("SELECT f.id, f.libro_id, l.titulo, f.pagina_desde, f.pagina_hasta, f.texto"
						+ " FROM libro_fragmento f JOIN libro l ON l.id = f.libro_id"
						+ " WHERE f.organization_id = ? AND " + BUSCABLE + " AND f.id IN (" + marcas + ")",
				(rs, n) -> new FragmentoEncontrado(rs.getLong(1), rs.getLong(2), rs.getString(3),
						rs.getInt(4), rs.getInt(5), rs.getString(6)),
				args.toArray());
	}

	private static BigDecimal puntaje(double valor) {
		return BigDecimal.valueOf(valor).setScale(4, RoundingMode.HALF_UP);
	}
}
