package com.akine.assistant.application;

import com.akine.platform.spi.listado.TextoDeBusqueda;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * La forma de una pregunta: lo que queda al sacarle todo lo que no es del dominio. Es el unico lugar
 * donde se normaliza.
 *
 * <p>Vocabulario <b>cerrado</b>: en minusculas y sin acentos, solo sobreviven las palabras de
 * {@link #VOCABULARIO}; cada numero pasa a {@code N} y <b>todo lo demas a {@code P}</b> (varias
 * seguidas, a una sola). Asi un nombre no llega a la huella se escriba como se escriba ("vino juan
 * perez", "Juan vino?"). La forma tampoco se guarda: solo su HMAC.
 *
 * <p><b>Costo aceptado:</b> una palabra del dominio que falte en la lista tambien pasa a {@code P} y
 * junta formas que son distintas, asi que la repeticion medida sale <b>optimista</b>.
 *
 * <p>Al agregar palabras: ninguna que tambien sea nombre o apellido. Por eso no estan los meses ni
 * los dias de la semana (Julio, Abril, Domingo); son parametros, como los numeros. Cambiar la lista
 * cambia las formas: lo contado antes y despues no se junta.
 *
 * @param texto        la forma; vacia si la pregunta no tiene ni palabras ni numeros
 * @param conHistorial si es una repregunta: "¿y ella?" no se resuelve igual que en frio
 */
record FormaDePregunta(String texto, boolean conHistorial) {

	private static final Set<String> VOCABULARIO = Set.of("""
			a al ante antes aun bajo como con contra cual cuales cuando cuanta cuantas cuanto cuantos de del
			desde despues donde durante e el ella ellas ellos en entre era es esa ese eso esta estan estas este
			esto estos fue fueron ha hace han hasta hay la las le les lo los mas me menos mi mis ni no nos o para
			pero por porque que quien quienes se segun ser si sin sobre son su sus tambien te tiene tienen todavia
			todo todos toda todas tu un una unas uno unos y ya yo vos algun alguna alguno algunos ningun ninguna
			cada otra otro otras otros mismo misma solo

			hoy ayer manana tarde noche semana semanas mes meses ano anos dia dias hora horas fecha periodo
			pasado pasada proximo proxima actual ultimo ultima ultimos ultimas primer primero primera siguiente
			anterior ahora momento

			abrir abre abri abrio agendar agenda agendados agendado agendame anotar anota anotame anotado
			anular anula anulado anulados anulada asistio asistieron asistencia atender atiende atienden atendio
			atendieron atendido atendidos avisar avisa buscar busca buscame cambiar cambia cambio cancelar cancela
			cancelo cancelado cancelados cancelada cargar carga cargame cargado cerrar cerra cerro cerrado cobrar
			cobra cobro cobros cobre cobramos cobrado cobraron confirmar confirmado consultar crear dar da dame
			deber debe deben debo decir deci decime dio dieron entrar entro faltar falta faltan falto faltaron
			hacer hago hacemos hizo hicieron hecho ingresar ingreso ingresos ir ver vence vencen vencio vencido
			vencidos vencida vencidas venir viene vienen vino vinieron mostrar mostrame muestra necesito pagar
			paga pago pagos pagamos pagado pagaron pasar paso poder puede pueden puedo podes poner pone quedar
			queda quedan quiero registrar registra registrado reprogramar reprograma reprogramado reservar reserva
			reservado saber sabes salir sale salio sacar saco tener tengo tenemos usar usa usado listar lista
			listame aplicar aplico aplicaron aplicado recomendar recomendas sirve conviene deberia
			abro cierro cierra cerraron invito agrego programo exporto configuro mando hice hicimos tuvimos puse
			atendi aplique llego dejo registro cargo cargada estuvo estuvieron hubo habia recibio recibieron
			cancelaron cobrale reservale cambiale reprogramale pasame cubre transfirio debia debiendo veo van
			alguien nadie algo veces

			abono abonos acceso actividad actividades adjunto adjuntos administrativo afiliado alta altas
			arancel aranceles asistente ausente ausentes ausencia ausencias autorizacion autorizaciones aviso
			avisos baja bajas bono bonos box boxes caja cancelaciones caso casos centro cita citas clase clases
			clinica clinico cobertura coberturas colaborador colaboradores comprobante comprobantes consulta
			consultas consultorio consultorios convenio convenios copago coseguro credito creditos cuenta cuentas
			cupo cupos dato datos debito deuda deudas deudor deudores diagnostico disponibilidad disponible
			disponibles documento egreso egresos efectivo ejercicio ejercicios equipo espacio espacios espera
			estado evolucion evoluciones factura facturas facturacion facturado feriado feriados ficha financiador
			financiadores gasto gastos historia historial honorarios horario horarios importe inscripcion
			inscripciones inscripto inscriptos instructor kinesiologo kinesiologa libre libres liquidacion lugar
			lugares medico mensaje mensajes monto movimiento movimientos notificacion notificaciones nuevo nueva
			nuevos nuevas numero obra social ocupacion oferta ofertas orden ordenes paciente pacientes pack packs
			pantalla particular pase pases pendiente pendientes permiso permisos persona personas plan planes
			plata practica practicas precio precios prepago presentacion presentaciones profesional profesionales
			recaudacion recaudado recepcion reporte reportes saldo saldos sede sedes serie series servicio
			servicios sesion sesiones solicitud sueldo tarjeta tarjetas tope total totales transferencia
			tratamiento tratamientos turno turnos usuario usuarios valor vencimiento venta ventas vigencia vigente
			vigentes
			accion atencion atenciones correo mail telefono celular dni sistema pesos kinesiologia ausentismo
			porcentaje arqueo contrasena licencia prepaga
			""".strip().split("\\s+"));

	private static final Pattern PALABRA_O_NUMERO = Pattern.compile("\\p{L}+|\\p{N}+");

	static FormaDePregunta de(String pregunta, boolean conHistorial) {
		List<String> partes = new ArrayList<>();
		Matcher m = PALABRA_O_NUMERO.matcher(pregunta == null ? "" : TextoDeBusqueda.plegar(pregunta));
		while (m.find()) {
			String parte = m.group();
			if (Character.isDigit(parte.codePointAt(0))) {
				parte = "N";
			}
			else if (!VOCABULARIO.contains(parte)) {
				parte = "P";
				if (!partes.isEmpty() && partes.getLast().equals(parte)) {
					continue;
				}
			}
			partes.add(parte);
		}
		return new FormaDePregunta(String.join(" ", partes), conHistorial);
	}
}
