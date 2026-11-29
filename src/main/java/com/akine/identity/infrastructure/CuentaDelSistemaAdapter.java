package com.akine.identity.infrastructure;

import com.akine.platform.spi.identity.CuentaDelSistema;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Implementa {@link CuentaDelSistema} leyendo la cuenta sembrada por {@code V60}; el id no cambia y se recuerda. */
@Component
public class CuentaDelSistemaAdapter implements CuentaDelSistema {

	private final CuentaRepository cuentaRepository;
	private volatile Long id;

	public CuentaDelSistemaAdapter(CuentaRepository cuentaRepository) {
		this.cuentaRepository = cuentaRepository;
	}

	@Override
	@Transactional(readOnly = true)
	public long accountId() {
		Long conocido = id;
		if (conocido == null) {
			conocido = cuentaRepository.findByEmailNormalizado(EMAIL)
					.orElseThrow(() -> new IllegalStateException("Falta la cuenta del sistema " + EMAIL + " (V60)"))
					.getId();
			id = conocido;
		}
		return conocido;
	}
}
