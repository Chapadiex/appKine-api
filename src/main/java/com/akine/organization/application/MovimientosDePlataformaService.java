package com.akine.organization.application;

import com.akine.organization.domain.port.MovimientosDePlataformaPort;
import com.akine.organization.domain.port.MovimientosDePlataformaPort.Filtro;
import com.akine.organization.domain.port.MovimientosDePlataformaPort.Movimiento;
import com.akine.organization.domain.port.MovimientosDePlataformaPort.Totales;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Registro de pagos de la plataforma (01/12/2026): cobros y cargos de todos los centros. */
@Service
public class MovimientosDePlataformaService {

	private final MovimientosDePlataformaPort movimientos;

	public MovimientosDePlataformaService(MovimientosDePlataformaPort movimientos) {
		this.movimientos = movimientos;
	}

	public record Pagina(List<Movimiento> contenido, long total, Totales totales) {
	}

	@Transactional(readOnly = true)
	public Pagina buscar(Filtro filtro, int pagina, int tamano) {
		return new Pagina(movimientos.buscar(filtro, pagina, tamano), movimientos.contar(filtro),
				movimientos.totales(filtro));
	}
}
