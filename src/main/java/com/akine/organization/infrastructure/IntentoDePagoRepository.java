package com.akine.organization.infrastructure;

import com.akine.organization.domain.IntentoDePago;
import com.akine.organization.domain.port.IntentoDePagoRepositoryPort;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

/** Intentos de pago con Mercado Pago (V55). */
public interface IntentoDePagoRepository
		extends JpaRepository<IntentoDePago, Long>, IntentoDePagoRepositoryPort {

	@Override
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select i from IntentoDePago i where i.referencia = :referencia")
	Optional<IntentoDePago> findByReferenciaForUpdate(@Param("referencia") UUID referencia);
}
