package com.akine.organization.application;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

import com.akine.organization.domain.Organization;
import com.akine.organization.domain.OrganizationArca;
import com.akine.organization.domain.port.OrganizationArcaRepositoryPort;
import com.akine.organization.domain.port.OrganizationRepositoryPort;
import com.akine.organization.spi.ArcaDelCentro;
import com.akine.organization.spi.CondicionIva;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Autoriza los comprobantes de un centro con su configuracion de ARCA
 * (docs/diseno/AKINE-arca-facturas.md §4). El numero es el ultimo autorizado mas uno y se pide con
 * la fila del centro tomada {@code FOR UPDATE}: dos emisiones a la vez se serializan y un rechazo no
 * gasta numero. La fecha del comprobante es la de hoy en Argentina, porque ARCA no admite fechas de
 * mas de diez dias atras; la del servicio, la del cobro.
 */
@Service
class ArcaDelCentroService implements ArcaDelCentro {

	private static final Logger log = LoggerFactory.getLogger(ArcaDelCentroService.class);
	private static final ZoneId ARGENTINA = ZoneId.of("America/Argentina/Buenos_Aires");

	private final OrganizationRepositoryPort organizationRepository;
	private final OrganizationArcaRepositoryPort arcaRepository;
	private final ArcaService arcaService;
	private final Clock clock;

	ArcaDelCentroService(OrganizationRepositoryPort organizationRepository,
			OrganizationArcaRepositoryPort arcaRepository, ArcaService arcaService) {
		this.organizationRepository = organizationRepository;
		this.arcaRepository = arcaRepository;
		this.arcaService = arcaService;
		this.clock = Clock.systemUTC();
	}

	@Override
	@Transactional(readOnly = true)
	public Optional<Emisor> emisor(long organizationId) {
		Optional<Organization> organizacion = organizationRepository.findByIdAndActiveTrue(organizationId);
		if (organizacion.isEmpty()) {
			return Optional.empty();
		}
		return arcaRepository.findByOrganizationId(organizationId).map(arca -> new Emisor(
				arca.getAmbiente(), arca.getCuit(), arca.getCondicionIva(), arca.getPuntoVenta(),
				razonSocial(organizacion.get()), organizacion.get().getFiscalAddressLine(),
				ArcaService.estado(arca, clock.instant()) == EstadoArca.LISTA,
				arca.isFacturarCobrosAutomaticamente()));
	}

	@Override
	@Transactional
	public Resultado autorizar(long organizationId, Pedido pedido) {
		Optional<OrganizationArca> fila = arcaRepository.findForUpdateByOrganizationId(organizationId);
		if (fila.isEmpty() || organizationRepository.findByIdAndActiveTrue(organizationId).isEmpty()) {
			return new Resultado.Rechazado("DATOS", "El centro no configuro ARCA: cargalo en Organizacion → ARCA");
		}
		OrganizationArca arca = fila.get();
		Instant ahora = clock.instant();
		try {
			arcaService.exigirListaParaProbar(arca, ahora);
			if (!"ARS".equals(pedido.moneda())) {
				throw new ServicioArca.FallaDeArca("DATOS", "Solo se facturan cobros en pesos");
			}
			ServicioArca servicio = arcaService.servicioPara(arca.getAmbiente());
			ServicioArca.Ticket ticket = arcaService.ticket(arca, servicio, ahora);
			CondicionIva condicion = arca.getCondicionIva();
			int tipo = condicion.tipoComprobante(pedido.clase());
			long numero = servicio.ultimoAutorizado(arca.getAmbiente(), ticket, arca.getCuit(),
					arca.getPuntoVenta(), tipo) + 1;
			LocalDate hoy = LocalDate.ofInstant(ahora, ARGENTINA);
			LocalDate servicioDesde = pedido.fechaDelServicio().isAfter(hoy) ? hoy : pedido.fechaDelServicio();
			ServicioArca.Cae cae = servicio.solicitarCae(arca.getAmbiente(), ticket, arca.getCuit(),
					new ServicioArca.Comprobante(arca.getPuntoVenta(), tipo, numero, hoy, servicioDesde,
							pedido.importe(), condicion == CondicionIva.RESPONSABLE_INSCRIPTO,
							pedido.receptorDocTipo(), pedido.receptorDocNro(), pedido.asociado()));
			return new Resultado.Autorizado(arca.getAmbiente(), arca.getCuit(), arca.getPuntoVenta(), tipo, numero,
					hoy, cae.cae(), cae.vence());
		}
		catch (ServicioArca.FallaDeArca falla) {
			log.info("ARCA no autorizo un comprobante: organizationId={} ambiente={} clase={} etapa={} detalle={}",
					organizationId, arca.getAmbiente(), pedido.clase(), falla.getEtapa(), falla.getMessage());
			return new Resultado.Rechazado(falla.getEtapa(), falla.getMessage());
		}
	}

	private static String razonSocial(Organization organizacion) {
		return organizacion.getLegalName() == null || organizacion.getLegalName().isBlank()
				? organizacion.getName() : organizacion.getLegalName();
	}
}
