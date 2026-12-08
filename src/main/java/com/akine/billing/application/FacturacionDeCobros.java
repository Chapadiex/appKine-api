package com.akine.billing.application;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.akine.billing.domain.ClaseComprobanteFiscal;
import com.akine.billing.domain.Cobro;
import com.akine.billing.domain.ComprobanteFiscal;
import com.akine.billing.domain.PermissionCodes;
import com.akine.billing.domain.exception.ArcaNoConfiguradaException;
import com.akine.billing.domain.exception.CobroAnuladoException;
import com.akine.billing.domain.exception.CobroNoAnuladoException;
import com.akine.billing.domain.exception.CobroNotAccessibleException;
import com.akine.billing.domain.exception.ComprobanteFiscalNotAccessibleException;
import com.akine.billing.domain.port.CobroRepositoryPort;
import com.akine.billing.domain.port.ComprobanteFiscalRepositoryPort;
import com.akine.organization.spi.ArcaDelCentro;
import com.akine.organization.spi.ClaseDeComprobante;
import com.akine.organization.spi.ConsultorioSnapshot;
import com.akine.organization.spi.PermissionGuard;
import com.akine.organization.spi.PermissionQuery;
import com.akine.person.spi.PacienteDirectory;
import com.akine.person.spi.PacienteSnapshot;
import com.akine.platform.spi.audit.AuditEntry;
import com.akine.platform.spi.audit.AuditTrail;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Factura electronica de los cobros al paciente y nota de credito al anularlos
 * (docs/diseno/AKINE-arca-facturas.md).
 *
 * <h2>El cobro nunca espera a ARCA</h2>
 *
 * <p>Todo corre despues del commit del cobro y en transacciones propias: la factura nace
 * {@code PENDIENTE} en una ({@code INSERT ... ON CONFLICT}, idempotente) y se autoriza en otra, que
 * empieza tomando la fila del comprobante {@code FOR UPDATE}. Un rechazo queda guardado con su
 * motivo y se reintenta con el mismo boton; nunca vuelve atras el cobro.
 *
 * <h2>Orden de los locks</h2>
 *
 * <p>Comprobante, despues {@code organization_arca} (lo toma {@link ArcaDelCentro#autorizar}). Con
 * el comprobante tomado se relee el cobro en {@code READ_COMMITTED}: si una anulacion entro antes,
 * la factura se cancela sin pedirla; si entra despues, su propia pasada espera este lock, ve la
 * factura autorizada y emite la nota de credito.
 */
@Service
public class FacturacionDeCobros {

	private static final Logger log = LoggerFactory.getLogger(FacturacionDeCobros.class);

	/** Codigos de ARCA (DocTipo). */
	static final int DOC_DNI = 96;
	static final int DOC_SIN_IDENTIFICAR = 99;

	private final ComprobanteFiscalRepositoryPort comprobantes;
	private final CobroRepositoryPort cobros;
	private final ArcaDelCentro arca;
	private final PacienteDirectory pacientes;
	private final CajaAcceso acceso;
	private final PermissionGuard permissionGuard;
	private final ImpresorDeComprobanteFiscal impresor;
	private final AuditTrail auditTrail;
	private final TransactionTemplate nueva;
	private final TransactionTemplate lectura;

	@SuppressWarnings("checkstyle:ParameterNumber")
	FacturacionDeCobros(
			ComprobanteFiscalRepositoryPort comprobantes,
			CobroRepositoryPort cobros,
			ArcaDelCentro arca,
			PacienteDirectory pacientes,
			CajaAcceso acceso,
			PermissionGuard permissionGuard,
			ImpresorDeComprobanteFiscal impresor,
			AuditTrail auditTrail,
			PlatformTransactionManager transactionManager) {
		this.comprobantes = comprobantes;
		this.cobros = cobros;
		this.arca = arca;
		this.pacientes = pacientes;
		this.acceso = acceso;
		this.permissionGuard = permissionGuard;
		this.impresor = impresor;
		this.auditTrail = auditTrail;
		this.nueva = new TransactionTemplate(transactionManager);
		this.nueva.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		this.nueva.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
		this.lectura = new TransactionTemplate(transactionManager);
		this.lectura.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		this.lectura.setReadOnly(true);
	}

	// =================================================================================
	// Casos de uso
	// =================================================================================

	/**
	 * Factura el cobro, o reintenta la factura rechazada. Si ya esta autorizada no hace nada.
	 *
	 * @throws CobroAnuladoException       el cobro esta anulado (409)
	 * @throws ArcaNoConfiguradaException  el centro no tiene ARCA lista (409)
	 */
	public List<ComprobanteFiscalView> facturar(OperatingActor actor, long consultorioId, long cobroId) {
		long organizationId = CajaAcceso.exigirContexto(actor);
		ConsultorioSnapshot sede = acceso.exigirSedeDelTenant(organizationId, consultorioId);
		exigirPermiso(actor, PermissionCodes.COBRO_REGISTER, organizationId, consultorioId);
		Cobro cobro = leerCobro(organizationId, consultorioId, cobroId);
		if (cobro.estaAnulado()) {
			throw new CobroAnuladoException(cobroId);
		}
		if (arca.emisor(organizationId).filter(ArcaDelCentro.Emisor::lista).isEmpty()) {
			throw new ArcaNoConfiguradaException();
		}
		emitirFactura(sede, cobroId, actor.accountId());
		return lectura.execute(estado -> vistas(organizationId, consultorioId, cobroId));
	}

	/**
	 * Emite (o reintenta) la nota de credito de la factura de un cobro anulado. Si la factura nunca se
	 * autorizo, la cancela.
	 *
	 * @throws CobroNoAnuladoException el cobro sigue vigente (409)
	 */
	public List<ComprobanteFiscalView> notaDeCredito(OperatingActor actor, long consultorioId, long cobroId) {
		long organizationId = CajaAcceso.exigirContexto(actor);
		ConsultorioSnapshot sede = acceso.exigirSedeDelTenant(organizationId, consultorioId);
		exigirPermiso(actor, PermissionCodes.COBRO_REGISTER, organizationId, consultorioId);
		acceso.exigirOperarCaja(actor, organizationId, consultorioId);
		if (!leerCobro(organizationId, consultorioId, cobroId).estaAnulado()) {
			throw new CobroNoAnuladoException(cobroId);
		}
		cancelarFactura(sede, cobroId, actor.accountId());
		return lectura.execute(estado -> vistas(organizationId, consultorioId, cobroId));
	}

	public List<ComprobanteFiscalView> delCobro(OperatingActor actor, long consultorioId, long cobroId) {
		long organizationId = CajaAcceso.exigirContexto(actor);
		acceso.exigirSedeDelTenant(organizationId, consultorioId);
		exigirPermiso(actor, PermissionCodes.COBRO_REGISTER, organizationId, consultorioId);
		leerCobro(organizationId, consultorioId, cobroId);
		return lectura.execute(estado -> vistas(organizationId, consultorioId, cobroId));
	}

	public Page<ComprobanteFiscalView> deLaSede(OperatingActor actor, long consultorioId, Pageable pagina) {
		long organizationId = CajaAcceso.exigirContexto(actor);
		acceso.exigirSedeDelTenant(organizationId, consultorioId);
		exigirPermiso(actor, PermissionCodes.COBRO_REGISTER, organizationId, consultorioId);
		return lectura.execute(estado -> comprobantes.deLaSede(organizationId, consultorioId, pagina)
				.map(ComprobanteFiscalView::de));
	}

	/**
	 * El PDF de un comprobante autorizado.
	 *
	 * @throws ComprobanteFiscalNotAccessibleException no existe, es de otra sede o no esta autorizado (404)
	 */
	public ComprobanteImpreso pdf(OperatingActor actor, long consultorioId, long comprobanteId) {
		long organizationId = CajaAcceso.exigirContexto(actor);
		ConsultorioSnapshot sede = acceso.exigirSedeDelTenant(organizationId, consultorioId);
		exigirPermiso(actor, PermissionCodes.COBRO_REGISTER, organizationId, consultorioId);
		ImpresorDeComprobanteFiscal.Impresion impresion = lectura.execute(estado -> {
			ComprobanteFiscal c = comprobantes.enLaSede(organizationId, consultorioId, comprobanteId)
					.filter(ComprobanteFiscal::autorizado)
					.orElseThrow(() -> new ComprobanteFiscalNotAccessibleException(comprobanteId));
			String asociado = c.getComprobanteAsociadoId() == null ? null
					: comprobantes.enLaSede(organizationId, consultorioId, c.getComprobanteAsociadoId())
							.map(f -> "Factura " + ComprobanteFiscalView.letra(f.getTipoComprobante()) + " "
									+ ComprobanteFiscalView.numero(f.getPuntoVenta(), f.getNumero()))
							.orElse(null);
			return impresion(c, sede, arca.emisor(organizationId), asociado);
		});
		String nombre = (impresion.titulo().replace(' ', '-') + "-" + impresion.letra() + "-" + impresion.numero())
				.toLowerCase() + ".pdf";
		return new ComprobanteImpreso(nombre, impresor.imprimir(impresion));
	}

	/** El PDF y el nombre con el que se descarga. */
	public record ComprobanteImpreso(String nombreArchivo, byte[] contenido) {
	}

	// =================================================================================
	// Emision, tambien desde la facturacion automatica
	// =================================================================================

	/** Crea la factura si falta y la pide a ARCA. Idempotente: con la factura autorizada no hace nada. */
	void emitirFactura(ConsultorioSnapshot sede, long cobroId, Long cuentaId) {
		long organizationId = sede.organizationId();
		long consultorioId = sede.id();
		nueva.executeWithoutResult(estado -> {
			Cobro cobro = cobros.findByIdInScope(organizationId, consultorioId, cobroId)
					.orElseThrow(() -> new CobroNotAccessibleException(cobroId));
			comprobantes.asegurarFactura(organizationId, consultorioId, cobroId, cobro.getTotal(), cobro.getMoneda(),
					cuentaId);
		});
		nueva.executeWithoutResult(estado -> {
			ComprobanteFiscal factura = comprobantes.facturaVivaParaActualizar(organizationId, cobroId).orElse(null);
			if (factura == null || factura.autorizado()) {
				return;
			}
			Cobro cobro = cobros.findByIdInScope(organizationId, consultorioId, cobroId)
					.orElseThrow(() -> new CobroNotAccessibleException(cobroId));
			if (cobro.estaAnulado()) {
				factura.cancelar();
				guardarYAuditar(factura, cuentaId, AuditEvents.COMPROBANTE_FISCAL_CANCELADO, Map.of());
				return;
			}
			fijarReceptor(factura, organizationId, cobro.getPersonaId());
			ArcaDelCentro.Resultado resultado = arca.autorizar(organizationId, new ArcaDelCentro.Pedido(
					ClaseDeComprobante.FACTURA, LocalDate.ofInstant(cobro.getCobradoEn(), ZoneId.of(sede.timezone())),
					factura.getImporte(), factura.getMoneda(), factura.getReceptorDocTipo(),
					factura.getReceptorDocNro(), null));
			aplicar(factura, resultado, cuentaId);
		});
	}

	/**
	 * El cobro se anulo: la factura autorizada se cancela con una nota de credito; la que nunca se
	 * autorizo, se cancela sin pedir nada a ARCA.
	 */
	void cancelarFactura(ConsultorioSnapshot sede, long cobroId, Long cuentaId) {
		long organizationId = sede.organizationId();
		long consultorioId = sede.id();
		Long facturaId = nueva.execute(estado -> {
			ComprobanteFiscal factura = comprobantes.facturaVivaParaActualizar(organizationId, cobroId).orElse(null);
			if (factura == null) {
				return null;
			}
			if (!factura.autorizado()) {
				factura.cancelar();
				guardarYAuditar(factura, cuentaId, AuditEvents.COMPROBANTE_FISCAL_CANCELADO, Map.of());
				return null;
			}
			comprobantes.asegurarNotaDeCredito(organizationId, consultorioId, cobroId, factura.getId(),
					factura.getImporte(), factura.getMoneda(), cuentaId);
			return factura.getId();
		});
		if (facturaId == null) {
			return;
		}
		nueva.executeWithoutResult(estado -> {
			ComprobanteFiscal nota = comprobantes.notaDeCreditoParaActualizar(organizationId, facturaId)
					.orElseThrow(() -> new IllegalStateException("La nota de credito de " + facturaId + " no existe"));
			if (nota.autorizado()) {
				return;
			}
			ComprobanteFiscal factura = comprobantes.enLaSede(organizationId, consultorioId, facturaId)
					.orElseThrow(() -> new ComprobanteFiscalNotAccessibleException(facturaId));
			nota.fijarReceptor(factura.getReceptorDocTipo(), factura.getReceptorDocNro(), factura.getReceptorNombre());
			ArcaDelCentro.Resultado resultado = arca.autorizar(organizationId, new ArcaDelCentro.Pedido(
					ClaseDeComprobante.NOTA_DE_CREDITO, factura.getFecha(), nota.getImporte(), nota.getMoneda(),
					nota.getReceptorDocTipo(), nota.getReceptorDocNro(), new ArcaDelCentro.Asociado(
							factura.getCuitEmisor(), factura.getPuntoVenta(), factura.getTipoComprobante(),
							factura.getNumero(), factura.getFecha())));
			aplicar(nota, resultado, cuentaId);
		});
	}

	// =================================================================================
	// Piezas
	// =================================================================================

	/** Consumidor final con el DNI del paciente si lo tiene; si no, sin identificar (99, numero 0). */
	private void fijarReceptor(ComprobanteFiscal comprobante, long organizationId, long personaId) {
		Optional<PacienteSnapshot> paciente = pacientes.find(organizationId, personaId);
		String nombre = paciente.map(p -> p.apellido() + ", " + p.nombre()).orElse("Consumidor final");
		Long dni = paciente.filter(p -> "DNI".equalsIgnoreCase(p.tipoDocumento()))
				.map(PacienteSnapshot::numeroDocumento)
				.map(numero -> numero.replaceAll("\\D", ""))
				.filter(numero -> !numero.isEmpty() && numero.length() <= 11)
				.map(Long::valueOf)
				.orElse(null);
		comprobante.fijarReceptor(dni == null ? DOC_SIN_IDENTIFICAR : DOC_DNI, dni == null ? 0L : dni, nombre);
	}

	private void aplicar(ComprobanteFiscal comprobante, ArcaDelCentro.Resultado resultado, Long cuentaId) {
		Map<String, String> detalle = new HashMap<>();
		detalle.put("clase", comprobante.getClase().name());
		detalle.put("cobroId", comprobante.getCobroId().toString());
		switch (resultado) {
			case ArcaDelCentro.Resultado.Autorizado a -> {
				comprobante.autorizar(a.ambiente().name(), a.cuit(), a.puntoVenta(), a.tipoComprobante(), a.numero(),
						a.fecha(), a.cae(), a.caeVence());
				detalle.put("ambiente", a.ambiente().name());
				detalle.put("numero", ComprobanteFiscalView.numero(a.puntoVenta(), a.numero()));
				detalle.put("tipoComprobante", Integer.toString(a.tipoComprobante()));
				guardarYAuditar(comprobante, cuentaId, AuditEvents.COMPROBANTE_FISCAL_AUTORIZADO, detalle);
				log.info("Comprobante autorizado: id={} cobroId={} clase={} {} {} CAE={}", comprobante.getId(),
						comprobante.getCobroId(), comprobante.getClase(), a.ambiente(),
						detalle.get("numero"), a.cae());
			}
			case ArcaDelCentro.Resultado.Rechazado r -> {
				comprobante.rechazar(r.detalle());
				detalle.put("etapa", r.etapa());
				guardarYAuditar(comprobante, cuentaId, AuditEvents.COMPROBANTE_FISCAL_RECHAZADO, detalle);
			}
		}
	}

	private void guardarYAuditar(ComprobanteFiscal comprobante, Long cuentaId, String accion,
			Map<String, String> detalle) {
		comprobantes.saveAndFlush(comprobante);
		auditTrail.record(new AuditEntry(
				comprobante.getOrganizationId(), comprobante.getConsultorioId(), cuentaId, accion,
				AuditEvents.ENTITY_COMPROBANTE_FISCAL, comprobante.getId(), null, null, detalle,
				comprobante.getDetalleRechazo(), AuditEvents.correlationId(), Instant.now()));
	}

	private ImpresorDeComprobanteFiscal.Impresion impresion(ComprobanteFiscal c, ConsultorioSnapshot sede,
			Optional<ArcaDelCentro.Emisor> emisor, String asociado) {
		boolean nota = c.getClase() == ClaseComprobanteFiscal.NOTA_DE_CREDITO;
		return new ImpresorDeComprobanteFiscal.Impresion(
				nota ? "Nota de credito" : "Factura",
				ComprobanteFiscalView.letra(c.getTipoComprobante()),
				c.getTipoComprobante(),
				ComprobanteFiscalView.numero(c.getPuntoVenta(), c.getNumero()),
				c.getPuntoVenta(),
				c.getNumero(),
				c.getFecha(),
				emisor.map(ArcaDelCentro.Emisor::razonSocial).orElse(""),
				c.getCuitEmisor(),
				emisor.map(e -> e.condicionIva() == null ? "" : condicion(e.condicionIva().name())).orElse(""),
				emisor.map(ArcaDelCentro.Emisor::domicilio).orElse(null),
				sede.name(),
				c.getReceptorNombre(),
				c.getReceptorDocTipo(),
				c.getReceptorDocNro(),
				nota ? "Anulacion del cobro de prestaciones de salud" : "Prestaciones de salud",
				c.getImporte(),
				c.getMoneda(),
				c.getCae(),
				c.getCaeVence(),
				asociado,
				"SIMULADO".equals(c.getAmbiente()));
	}

	private static String condicion(String nombre) {
		return switch (nombre) {
			case "MONOTRIBUTO" -> "Responsable Monotributo";
			case "RESPONSABLE_INSCRIPTO" -> "IVA Responsable Inscripto";
			default -> "IVA Exento";
		};
	}

	private List<ComprobanteFiscalView> vistas(long organizationId, long consultorioId, long cobroId) {
		return comprobantes.delCobro(organizationId, consultorioId, cobroId).stream()
				.map(ComprobanteFiscalView::de).toList();
	}

	private Cobro leerCobro(long organizationId, long consultorioId, long cobroId) {
		return lectura.execute(estado -> cobros.findByIdInScope(organizationId, consultorioId, cobroId)
				.orElseThrow(() -> new CobroNotAccessibleException(cobroId)));
	}

	private void exigirPermiso(OperatingActor actor, String permiso, long organizationId, long consultorioId) {
		permissionGuard.requirePermission(new PermissionQuery(
				actor.accountId(), permiso, organizationId, consultorioId, null, Instant.now()));
	}
}
