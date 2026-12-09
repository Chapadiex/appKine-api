package com.akine.organization.infrastructure;

import com.akine.organization.domain.EtiquetasDeLaConsola;
import com.akine.organization.domain.PedidoDeCambioDePlan;
import com.akine.organization.domain.port.PedidoDeCambioDePlanRepositoryPort;
import com.akine.platform.spi.listado.TextoDeBusqueda;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Pedidos de cambio de plan (V50). Dos consultas en vez de una con {@code :estado is null}, por el
 * mismo motivo que {@link SolicitudDePruebaRepository}: PostgreSQL no tipa ese parametro nulo.
 */
public interface PedidoDeCambioDePlanRepository
		extends JpaRepository<PedidoDeCambioDePlan, Long>, PedidoDeCambioDePlanRepositoryPort {

	@Override
	default Page<PedidoDeCambioDePlan> buscar(PedidoDeCambioDePlan.Estado estado, String q, Pageable pageable) {
		String patron = TextoDeBusqueda.hay(q) ? TextoDeBusqueda.patronLike(q) : "%";
		// El estado y el plan se ven con otro texto que el guardado ("Aprobado", "Inicial"): se traducen.
		List<PedidoDeCambioDePlan.Estado> porTexto = EtiquetasDeLaConsola.porTexto(
				EtiquetasDeLaConsola.ESTADO_DE_PEDIDO, q);
		boolean porEstado = !porTexto.isEmpty();
		List<PedidoDeCambioDePlan.Estado> estados = porEstado ? porTexto
				: List.of(PedidoDeCambioDePlan.Estado.PENDIENTE);
		List<String> planes = EtiquetasDeLaConsola.planesPorTexto(q);
		return estado == null ? buscarTodos(patron, planes, porEstado, estados, pageable)
				: buscarPorEstado(estado, patron, planes, porEstado, estados, pageable);
	}

	@Query("""
			select p from PedidoDeCambioDePlan p, Organization o
			 where o.id = p.organizationId and (o.name like :patron or (:porEstado = true and p.estado in :estados) or exists (
			       select 1 from Plan pl where (pl.code = p.planCode or pl.code = p.planCodeAnterior)
			          and (pl.name like :patron or pl.code like :patron or pl.code in :planes)))
			 order by p.createdAt desc, p.id desc
			""")
	Page<PedidoDeCambioDePlan> buscarTodos(@Param("patron") String patron,
			@Param("planes") List<String> planes, @Param("porEstado") boolean porEstado,
			@Param("estados") List<PedidoDeCambioDePlan.Estado> estados, Pageable pageable);

	@Query("""
			select p from PedidoDeCambioDePlan p, Organization o
			 where o.id = p.organizationId and p.estado = :estado and (o.name like :patron or (:porEstado = true and p.estado in :estados) or exists (
			       select 1 from Plan pl where (pl.code = p.planCode or pl.code = p.planCodeAnterior)
			          and (pl.name like :patron or pl.code like :patron or pl.code in :planes)))
			 order by p.createdAt desc, p.id desc
			""")
	Page<PedidoDeCambioDePlan> buscarPorEstado(@Param("estado") PedidoDeCambioDePlan.Estado estado,
			@Param("patron") String patron, @Param("planes") List<String> planes,
			@Param("porEstado") boolean porEstado,
			@Param("estados") List<PedidoDeCambioDePlan.Estado> estados, Pageable pageable);
}
