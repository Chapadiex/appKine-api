package com.akine.billing.infrastructure;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import com.akine.billing.domain.ComprobanteFiscal;
import com.akine.billing.domain.port.ComprobanteFiscalRepositoryPort;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Acceso a {@code comprobante_fiscal}. Los INSERT van nativos por el {@code ON CONFLICT} parcial. */
public interface ComprobanteFiscalRepository
		extends JpaRepository<ComprobanteFiscal, Long>, ComprobanteFiscalRepositoryPort {

	@Override
	@Modifying
	@Query(value = """
			INSERT INTO comprobante_fiscal (organization_id, consultorio_id, cobro_id, clase, estado, importe, moneda,
			    intentos, creado_por_cuenta_id, version, created_at, updated_at)
			VALUES (:organizationId, :consultorioId, :cobroId, 'FACTURA', 'PENDIENTE', :importe, :moneda, 0, :cuentaId,
			    0, now(), now())
			ON CONFLICT (cobro_id) WHERE clase = 'FACTURA' AND estado <> 'CANCELADO' DO NOTHING""", nativeQuery = true)
	void asegurarFactura(@Param("organizationId") long organizationId, @Param("consultorioId") long consultorioId,
			@Param("cobroId") long cobroId, @Param("importe") BigDecimal importe, @Param("moneda") String moneda,
			@Param("cuentaId") Long cuentaId);

	@Override
	@Modifying
	@Query(value = """
			INSERT INTO comprobante_fiscal (organization_id, consultorio_id, cobro_id, clase, comprobante_asociado_id,
			    estado, importe, moneda, intentos, creado_por_cuenta_id, version, created_at, updated_at)
			VALUES (:organizationId, :consultorioId, :cobroId, 'NOTA_DE_CREDITO', :facturaId, 'PENDIENTE', :importe,
			    :moneda, 0, :cuentaId, 0, now(), now())
			ON CONFLICT (comprobante_asociado_id) WHERE clase = 'NOTA_DE_CREDITO' DO NOTHING""", nativeQuery = true)
	void asegurarNotaDeCredito(@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId, @Param("cobroId") long cobroId,
			@Param("facturaId") long facturaId, @Param("importe") BigDecimal importe, @Param("moneda") String moneda,
			@Param("cuentaId") Long cuentaId);

	@Override
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
			select c from ComprobanteFiscal c where c.organizationId = :organizationId and c.cobroId = :cobroId
			and c.clase = com.akine.billing.domain.ClaseComprobanteFiscal.FACTURA
			and c.estado <> com.akine.billing.domain.EstadoComprobanteFiscal.CANCELADO""")
	Optional<ComprobanteFiscal> facturaVivaParaActualizar(@Param("organizationId") long organizationId,
			@Param("cobroId") long cobroId);

	@Override
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
			select c from ComprobanteFiscal c where c.organizationId = :organizationId
			and c.comprobanteAsociadoId = :facturaId
			and c.clase = com.akine.billing.domain.ClaseComprobanteFiscal.NOTA_DE_CREDITO""")
	Optional<ComprobanteFiscal> notaDeCreditoParaActualizar(@Param("organizationId") long organizationId,
			@Param("facturaId") long facturaId);

	@Override
	@Query("""
			select c from ComprobanteFiscal c where c.organizationId = :organizationId
			and c.consultorioId = :consultorioId and c.cobroId = :cobroId order by c.id""")
	List<ComprobanteFiscal> delCobro(@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId, @Param("cobroId") long cobroId);

	@Override
	@Query("""
			select c from ComprobanteFiscal c where c.organizationId = :organizationId
			and c.consultorioId = :consultorioId and c.id = :id""")
	Optional<ComprobanteFiscal> enLaSede(@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId, @Param("id") long comprobanteId);

	@Override
	@Query(value = """
			select c from ComprobanteFiscal c where c.organizationId = :organizationId
			and c.consultorioId = :consultorioId order by c.createdAt desc, c.id desc""",
			countQuery = """
			select count(c) from ComprobanteFiscal c where c.organizationId = :organizationId
			and c.consultorioId = :consultorioId""")
	Page<ComprobanteFiscal> deLaSede(@Param("organizationId") long organizationId,
			@Param("consultorioId") long consultorioId, Pageable pagina);
}
