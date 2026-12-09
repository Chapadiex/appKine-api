package com.akine.organization.infrastructure;

import com.akine.organization.domain.EtiquetasDeLaConsola;
import com.akine.organization.domain.SolicitudDePrueba;
import com.akine.organization.domain.port.SolicitudDePruebaRepositoryPort;
import com.akine.platform.spi.listado.TextoDeBusqueda;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Pedidos de prueba gratis (V28). Global: sin organization_id hasta aprobarse.
 *
 * <p>Dos consultas en vez de una con {@code :estado is null}: PostgreSQL no puede tipar un
 * parametro nulo dentro de esa comparacion. El texto llega siempre como patron ({@code %} =
 * todo).
 */
public interface SolicitudDePruebaRepository
		extends JpaRepository<SolicitudDePrueba, Long>, SolicitudDePruebaRepositoryPort {

	@Override
	default Page<SolicitudDePrueba> buscar(SolicitudDePrueba.Estado estado, String q, Pageable pageable) {
		String patron = TextoDeBusqueda.hay(q) ? TextoDeBusqueda.patronLike(q) : "%";
		// Estado y sedes se ven como "Aprobado" o "Hasta tres sedes": se traducen a sus codigos.
		List<SolicitudDePrueba.Estado> porEstado = EtiquetasDeLaConsola.porTexto(
				EtiquetasDeLaConsola.ESTADO_DE_SOLICITUD, q);
		List<SolicitudDePrueba.Sedes> porSedes = EtiquetasDeLaConsola.porTexto(EtiquetasDeLaConsola.SEDES, q);
		boolean hayEstado = !porEstado.isEmpty();
		boolean haySedes = !porSedes.isEmpty();
		List<SolicitudDePrueba.Estado> estados = hayEstado ? porEstado : List.of(SolicitudDePrueba.Estado.PENDIENTE);
		List<SolicitudDePrueba.Sedes> sedes = haySedes ? porSedes : List.of(SolicitudDePrueba.Sedes.UNA);
		return estado == null ? buscarTodas(patron, hayEstado, estados, haySedes, sedes, pageable)
				: buscarPorEstado(estado, patron, hayEstado, estados, haySedes, sedes, pageable);
	}

	@Query("""
			select s from SolicitudDePrueba s
			 where s.nombreCentro like :patron or s.email like :patron
			    or s.nombre like :patron or s.apellido like :patron
			    or concat(s.nombre, ' ', s.apellido) like :patron
			    or (:hayEstado = true and s.estado in :estados) or (:haySedes = true and s.sedes in :sedes)
			 order by s.createdAt desc, s.id desc
			""")
	Page<SolicitudDePrueba> buscarTodas(@Param("patron") String patron,
			@Param("hayEstado") boolean hayEstado, @Param("estados") List<SolicitudDePrueba.Estado> estados,
			@Param("haySedes") boolean haySedes, @Param("sedes") List<SolicitudDePrueba.Sedes> sedes, Pageable pageable);

	@Query("""
			select s from SolicitudDePrueba s
			 where s.estado = :estado
			   and (s.nombreCentro like :patron or s.email like :patron
			        or s.nombre like :patron or s.apellido like :patron
			        or concat(s.nombre, ' ', s.apellido) like :patron
			    or (:hayEstado = true and s.estado in :estados) or (:haySedes = true and s.sedes in :sedes))
			 order by s.createdAt desc, s.id desc
			""")
	Page<SolicitudDePrueba> buscarPorEstado(@Param("estado") SolicitudDePrueba.Estado estado,
			@Param("patron") String patron, @Param("hayEstado") boolean hayEstado, @Param("estados") List<SolicitudDePrueba.Estado> estados,
			@Param("haySedes") boolean haySedes, @Param("sedes") List<SolicitudDePrueba.Sedes> sedes, Pageable pageable);
}
