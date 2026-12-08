package com.akine.organization.application;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.akine.organization.domain.Cuit;
import com.akine.organization.domain.Organization;
import com.akine.organization.domain.OrganizationArca;
import com.akine.organization.domain.exception.OrganizationNotFoundException;
import com.akine.organization.domain.port.OrganizationArcaRepositoryPort;
import com.akine.organization.domain.port.OrganizationRepositoryPort;
import com.akine.organization.spi.AmbienteArca;
import com.akine.organization.spi.CondicionIva;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Configuracion de ARCA de cada centro (docs/diseno/AKINE-arca.md): datos fiscales, certificado y
 * prueba de conexion. La usan el ORG_ADMIN y la plataforma; quien puede llamar lo decide el
 * controller. Nunca devuelve ni audita la clave privada ni el ticket.
 */
@Service
public class ArcaService {

	private static final Logger log = LoggerFactory.getLogger(ArcaService.class);

	private final OrganizationRepositoryPort organizationRepository;
	private final OrganizationArcaRepositoryPort arcaRepository;
	private final List<ServicioArca> servicios;
	private final CifradorDeArca cifrador;
	private final AuditTrail auditTrail;
	private final Clock clock;

	@Autowired
	public ArcaService(
			OrganizationRepositoryPort organizationRepository,
			OrganizationArcaRepositoryPort arcaRepository,
			List<ServicioArca> servicios,
			CifradorDeArca cifrador,
			AuditTrail auditTrail) {
		this(organizationRepository, arcaRepository, servicios, cifrador, auditTrail, Clock.systemUTC());
	}

	ArcaService(
			OrganizationRepositoryPort organizationRepository,
			OrganizationArcaRepositoryPort arcaRepository,
			List<ServicioArca> servicios,
			CifradorDeArca cifrador,
			AuditTrail auditTrail,
			Clock clock) {
		this.organizationRepository = organizationRepository;
		this.arcaRepository = arcaRepository;
		this.servicios = servicios;
		this.cifrador = cifrador;
		this.auditTrail = auditTrail;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public ArcaView ver(long organizationId) {
		Organization organizacion = exigirVigente(organizationId);
		return arcaRepository.findByOrganizationId(organizationId)
				.map(arca -> vista(arca, organizacion))
				.orElseGet(() -> new ArcaView(organizationId, 0L, EstadoArca.SIN_CONFIGURAR, AmbienteArca.SIMULADO,
						null, null, null, cuitSugerido(organizacion), null, null, false, null, null, null, false));
	}

	/**
	 * Cambia CUIT, condicion frente al IVA, punto de venta y ambiente.
	 *
	 * @throws CampoInvalidoException            el CUIT no cierra el digito verificador (400)
	 * @throws OptimisticLockingFailureException la version quedo vieja (409 concurrent-modification)
	 */
	@Transactional
	public ArcaView actualizar(long organizationId, String cuit, CondicionIva condicionIva, int puntoVenta,
			AmbienteArca ambiente, Boolean facturarCobrosAutomaticamente, long versionEsperada, Long actorAccountId) {
		Organization organizacion = exigirVigente(organizationId);
		if (!Cuit.esValido(cuit)) {
			throw new CampoInvalidoException("cuit", "El CUIT no es valido: revisa los 11 digitos");
		}
		OrganizationArca arca = tomar(organizationId, versionEsperada);
		AmbienteArca ambienteAnterior = arca.getAmbiente();
		arca.cambiarDatos(Cuit.normalizar(cuit), condicionIva, puntoVenta, ambiente);
		if (facturarCobrosAutomaticamente != null) {
			arca.cambiarFacturacionAutomatica(facturarCobrosAutomaticamente);
		}
		OrganizationArca guardada = arcaRepository.saveAndFlush(arca);

		Map<String, String> detalle = new HashMap<>();
		detalle.put("ambienteAnterior", ambienteAnterior.name());
		detalle.put("ambiente", ambiente.name());
		detalle.put("condicionIva", condicionIva.name());
		detalle.put("puntoVenta", Integer.toString(puntoVenta));
		detalle.put("facturarCobrosAutomaticamente", Boolean.toString(guardada.isFacturarCobrosAutomaticamente()));
		auditar(organizationId, actorAccountId, AuditEvents.ORGANIZATION_ARCA_UPDATED, detalle);
		return vista(guardada, organizacion);
	}

	/**
	 * Genera una clave nueva y devuelve el pedido de certificado (CSR) para subir a ARCA. Borra el
	 * certificado anterior: deja de valer con la clave nueva.
	 *
	 * @throws CampoInvalidoException falta el CUIT, que va en el sujeto del pedido (400)
	 */
	@Transactional
	public SolicitudDeCertificadoArca solicitarCertificado(long organizationId, long versionEsperada,
			Long actorAccountId) {
		Organization organizacion = exigirVigente(organizationId);
		OrganizationArca arca = tomar(organizationId, versionEsperada);
		if (arca.getCuit() == null) {
			throw new CampoInvalidoException("cuit", "Carga y guarda primero el CUIT: va en el pedido del certificado");
		}
		String razonSocial = organizacion.getLegalName() == null || organizacion.getLegalName().isBlank()
				? organizacion.getName() : organizacion.getLegalName();
		CertificadosArca.ClaveYPedido generado =
				CertificadosArca.generar(razonSocial, arca.getCuit(), organizationId);
		arca.reemplazarClave(cifrador.cifrar(generado.clavePrivadaPem()));
		OrganizationArca guardada = arcaRepository.saveAndFlush(arca);
		auditar(organizationId, actorAccountId, AuditEvents.ORGANIZATION_ARCA_CERTIFICADO,
				Map.of("accion", "PEDIDO_GENERADO"));
		return new SolicitudDeCertificadoArca(generado.csrPem(), vista(guardada, organizacion));
	}

	/**
	 * Carga el certificado que emitio ARCA. Sin clave en el pedido usa la generada en AKINE.
	 *
	 * @throws CampoInvalidoException certificado ilegible, vencido, de otro CUIT o de otra clave (400)
	 */
	@Transactional
	public ArcaView cargarCertificado(long organizationId, String certificadoPem, String clavePrivadaPem,
			long versionEsperada, Long actorAccountId) {
		Organization organizacion = exigirVigente(organizationId);
		OrganizationArca arca = tomar(organizationId, versionEsperada);
		String clave = clavePrivadaPem != null && !clavePrivadaPem.isBlank() ? clavePrivadaPem : claveGuardada(arca);
		CertificadosArca.CertificadoLeido leido =
				CertificadosArca.leer(certificadoPem, clave, arca.getCuit(), clock.instant());
		arca.cargarCertificado(certificadoPem.trim(), leido.sujeto(), leido.vence(), cifrador.cifrar(clave));
		OrganizationArca guardada = arcaRepository.saveAndFlush(arca);
		auditar(organizationId, actorAccountId, AuditEvents.ORGANIZATION_ARCA_CERTIFICADO, Map.of(
				"accion", clavePrivadaPem != null && !clavePrivadaPem.isBlank() ? "CERTIFICADO_Y_CLAVE" : "CERTIFICADO",
				"vence", leido.vence().toString()));
		return vista(guardada, organizacion);
	}

	/**
	 * Prueba la conexion: pide (o reusa) el ticket de WSAA, consulta el estado de WSFEv1 y el ultimo
	 * comprobante del punto de venta. La fila se toma {@code FOR UPDATE}: dos pruebas a la vez
	 * pedirian dos tickets y ARCA rechaza el segundo.
	 */
	@Transactional
	public ArcaPruebaView probar(long organizationId, Long actorAccountId) {
		exigirVigente(organizationId);
		arcaRepository.asegurarFila(organizationId);
		OrganizationArca arca = arcaRepository.findForUpdateByOrganizationId(organizationId)
				.orElseThrow(() -> new OrganizationNotFoundException(organizationId));
		Instant ahora = clock.instant();
		AmbienteArca ambiente = arca.getAmbiente();
		String etapa = null;
		String detalle;
		Long ultimo = null;
		String tipo = arca.getCondicionIva() == null ? null
				: "Factura " + arca.getCondicionIva().letra();
		try {
			exigirListaParaProbar(arca, ahora);
			ServicioArca servicio = servicioPara(ambiente);
			ServicioArca.Ticket ticket = ticket(arca, servicio, ahora);
			servicio.verificarServicio(ambiente);
			ultimo = servicio.ultimoAutorizado(ambiente, ticket, arca.getCuit(), arca.getPuntoVenta(),
					arca.getCondicionIva().tipoComprobanteConsumidorFinal());
			detalle = "Conexion correcta" + (ambiente.real() ? "" : " (simulada)") + ". Ultima " + tipo
					+ " autorizada: " + String.format("%05d-%08d", arca.getPuntoVenta(), ultimo) + ".";
		}
		catch (ServicioArca.FallaDeArca falla) {
			etapa = falla.getEtapa();
			detalle = falla.getMessage();
			log.info("Prueba de ARCA fallida: organizationId={} ambiente={} etapa={} detalle={}",
					organizationId, ambiente, etapa, detalle);
		}
		boolean ok = etapa == null;
		arca.registrarPrueba(ahora, ok, detalle);
		OrganizationArca guardada = arcaRepository.saveAndFlush(arca);

		Map<String, String> auditado = new HashMap<>();
		auditado.put("ambiente", ambiente.name());
		auditado.put("ok", Boolean.toString(ok));
		if (etapa != null) {
			auditado.put("etapa", etapa);
		}
		auditar(organizationId, actorAccountId, AuditEvents.ORGANIZATION_ARCA_PRUEBA, auditado);
		return new ArcaPruebaView(ok, ambiente, etapa, detalle, tipo, ultimo, ahora, guardada.getVersion());
	}

	void exigirListaParaProbar(OrganizationArca arca, Instant ahora) {
		if (!arca.datosCompletos()) {
			throw new ServicioArca.FallaDeArca("DATOS",
					"Faltan datos: carga el CUIT, la condicion frente al IVA y el punto de venta");
		}
		if (!arca.getAmbiente().real()) {
			return;
		}
		if (arca.getCertificadoPem() == null || arca.getClavePrivadaCifrada() == null) {
			throw new ServicioArca.FallaDeArca("CERTIFICADO",
					"Falta el certificado de ARCA. Para probar sin certificado, elegi el ambiente Simulado");
		}
		if (!arca.getCertificadoVence().isAfter(ahora)) {
			throw new ServicioArca.FallaDeArca("CERTIFICADO", "El certificado esta vencido: genera uno nuevo");
		}
	}

	/** El ticket guardado si sigue vigente; si no, uno nuevo de WSAA, que se guarda cifrado. */
	ServicioArca.Ticket ticket(OrganizationArca arca, ServicioArca servicio, Instant ahora) {
		AmbienteArca ambiente = arca.getAmbiente();
		if (!ambiente.real()) {
			return servicio.acceder(ambiente, null);
		}
		if (arca.ticketVigente(ahora)) {
			String[] partes = cifrador.descifrar(arca.getTicketCifrado()).split("\n", 2);
			return new ServicioArca.Ticket(partes[0], partes[1], arca.getTicketVence());
		}
		ServicioArca.Credencial credencial = new ServicioArca.Credencial(
				arca.getCertificadoPem(), cifrador.descifrar(arca.getClavePrivadaCifrada()));
		ServicioArca.Ticket nuevo = servicio.acceder(ambiente, credencial);
		arca.guardarTicket(cifrador.cifrar(nuevo.token() + "\n" + nuevo.sign()), nuevo.vence());
		return nuevo;
	}

	ServicioArca servicioPara(AmbienteArca ambiente) {
		return servicios.stream().filter(s -> s.atiende(ambiente)).findFirst()
				.orElseThrow(() -> new IllegalStateException("No hay servicio de ARCA para " + ambiente));
	}

	private String claveGuardada(OrganizationArca arca) {
		if (arca.getClavePrivadaCifrada() == null) {
			throw new CampoInvalidoException("clavePrivadaPem",
					"No hay una clave generada en AKINE: genera el pedido de certificado o subi la clave "
							+ "junto con el certificado");
		}
		return cifrador.descifrar(arca.getClavePrivadaCifrada());
	}

	/** La fila (creandola si hace falta) con la version que el cliente leyo. */
	private OrganizationArca tomar(long organizationId, long versionEsperada) {
		arcaRepository.asegurarFila(organizationId);
		OrganizationArca arca = arcaRepository.findByOrganizationId(organizationId)
				.orElseThrow(() -> new OrganizationNotFoundException(organizationId));
		if (arca.getVersion() != versionEsperada) {
			throw new OptimisticLockingFailureException("La configuracion de ARCA fue modificada por otra operacion");
		}
		return arca;
	}

	private ArcaView vista(OrganizationArca arca, Organization organizacion) {
		Instant ahora = clock.instant();
		return new ArcaView(arca.getOrganizationId(), arca.getVersion(), estado(arca, ahora), arca.getAmbiente(),
				arca.getCuit(), arca.getCondicionIva(), arca.getPuntoVenta(), cuitSugerido(organizacion),
				arca.getCertificadoSujeto(), arca.getCertificadoVence(),
				arca.getClavePrivadaCifrada() != null && arca.getCertificadoPem() == null,
				arca.getUltimaPruebaEn(), arca.getUltimaPruebaOk(), arca.getUltimaPruebaDetalle(),
				arca.isFacturarCobrosAutomaticamente());
	}

	static EstadoArca estado(OrganizationArca arca, Instant ahora) {
		if (!arca.datosCompletos()) {
			return EstadoArca.SIN_CONFIGURAR;
		}
		if (!arca.getAmbiente().real()) {
			return EstadoArca.LISTA;
		}
		if (arca.getCertificadoPem() == null) {
			return EstadoArca.ESPERANDO_CERTIFICADO;
		}
		return arca.getCertificadoVence().isAfter(ahora) ? EstadoArca.LISTA : EstadoArca.CERTIFICADO_VENCIDO;
	}

	private static String cuitSugerido(Organization organizacion) {
		String taxId = organizacion.getTaxId();
		return taxId != null && Cuit.esValido(taxId) ? Cuit.normalizar(taxId) : null;
	}

	private void auditar(long organizationId, Long actorAccountId, String accion, Map<String, String> detalle) {
		auditTrail.record(new AuditEntry(
				organizationId, null, actorAccountId, accion, AuditEvents.ENTITY_ORGANIZATION, organizationId,
				null, null, detalle, null, AuditEvents.correlationId(), Instant.now()));
	}

	private Organization exigirVigente(long organizationId) {
		return organizationRepository.findByIdAndActiveTrue(organizationId)
				.orElseThrow(() -> new OrganizationNotFoundException(organizationId));
	}

	/** El pedido de certificado para subir a ARCA, y la configuracion ya con la clave nueva. */
	public record SolicitudDeCertificadoArca(String csrPem, ArcaView arca) {
	}
}
