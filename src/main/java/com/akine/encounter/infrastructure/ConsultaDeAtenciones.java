package com.akine.encounter.infrastructure;

import com.akine.encounter.domain.port.AtencionesDePresencia;
import java.sql.Timestamp;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class ConsultaDeAtenciones implements AtencionesDePresencia {
 private final NamedParameterJdbcTemplate jdbc;
 ConsultaDeAtenciones(NamedParameterJdbcTemplate jdbc) { this.jdbc = jdbc; }

 @Override
 public Resultado consultar(Filtro f) {
  if ((f.historias() != null && f.historias().isEmpty()) ||
      (f.profesionales() != null && f.profesionales().isEmpty())) return new Resultado(0, java.util.List.of());
  String where = " FROM sesion WHERE organization_id=:org AND consultorio_id=:sede"
      + " AND iniciada_en>=:desde AND iniciada_en<:hasta AND deleted_at IS NULL";
  var p = new MapSqlParameterSource().addValue("org", f.organizacion()).addValue("sede", f.sede())
      .addValue("desde", Timestamp.from(f.desde())).addValue("hasta", Timestamp.from(f.hasta()));
  if (f.historias() != null) { where += " AND historia_clinica_id IN (:historias)"; p.addValue("historias", f.historias()); }
  if (f.profesionales() != null) { where += " AND profesional_membership_id IN (:profesionales)"; p.addValue("profesionales", f.profesionales()); }
  if (f.estado() != null) { where += " AND estado=:estado"; p.addValue("estado", f.estado()); }
  if (f.conTurno() != null) where += f.conTurno() ? " AND turno_id IS NOT NULL" : " AND turno_id IS NULL";
  long total = jdbc.queryForObject("SELECT count(*)" + where, p, Long.class);
  var filas = jdbc.query("SELECT id, historia_clinica_id, iniciada_en, estado, oferta_id, profesional_membership_id, turno_id"
      + where + " ORDER BY iniciada_en DESC, id DESC LIMIT 30", p, (rs, n) -> new Fila(
       rs.getLong(1), rs.getLong(2), rs.getTimestamp(3).toInstant(), rs.getString(4), rs.getLong(5), rs.getLong(6), rs.getObject(7) != null));
  return new Resultado(total, filas);
 }
}
