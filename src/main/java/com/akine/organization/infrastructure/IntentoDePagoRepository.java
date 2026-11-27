package com.akine.organization.infrastructure;

import com.akine.organization.domain.IntentoDePago;
import com.akine.organization.domain.port.IntentoDePagoRepositoryPort;
import org.springframework.data.jpa.repository.JpaRepository;

/** Intentos de pago con Mercado Pago (V55). */
public interface IntentoDePagoRepository
		extends JpaRepository<IntentoDePago, Long>, IntentoDePagoRepositoryPort {
}
