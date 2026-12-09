// Chequeo de la siembra contra el set, SIN modelo y sin costo: para cada pregunta de agente-preguntas.json
// y agente-preguntas-control.json corre una consulta SQL sobre la base sembrada por sembrar-agente.mjs y
// comprueba que cada `debeContener` tenga su dato (y que el dato de un `noDebeContener` no esté en lo que
// la pregunta mira). Sirve para saber, antes de gastar una corrida, que una falla de la evaluación es del
// asistente y no de una pregunta que describe algo que la base no tiene (#282).
//
//   AKINE_PSQL="docker compose -p akine-eval282 exec -T postgres psql -U akine -d akine_eval" \
//     node docs/asistente/evaluacion/chequear-siembra.mjs [--estado .estado/agente-siembra.json] [--set a.json,b.json]
//
// AKINE_PSQL es el comando que abre psql contra la base (por defecto el del compose de desarrollo). Cada
// consulta devuelve texto; se normaliza igual que evaluar-agente.mjs (minúsculas, sin tildes, "18.000" →
// "18000") y se busca cada elemento de `debeContener` (un arreglo es "alguno de"). Cuando lo esperado es una
// palabra y no un dato ("faltó", "tope", "permiso"), la consulta traduce el hecho de la base a esa palabra
// con un CASE: lo que se comprueba es el hecho (turno AUSENTE, sesiones cubiertas ≥ tope, rol sin hc:read).
// Las palabras que no tienen hecho detrás (la ventana de "30 días" del asistente, el eco de un nombre
// nuevo que trae la propia pregunta) se listan como REDACCION y no se buscan.
//
// Sale con código 1 si alguna pregunta no tiene su dato.
import { execFileSync } from 'node:child_process';
import { readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const dir = dirname(fileURLToPath(import.meta.url));
const args = process.argv.slice(2);
const valor = (n, d) => {
  const i = args.indexOf(`--${n}`);
  return i >= 0 && args[i + 1] ? args[i + 1] : d;
};
const estado = JSON.parse(readFileSync(valor('estado', join(dir, '.estado', 'agente-siembra.json')), 'utf8'));
const SETS = valor('set', 'agente-preguntas.json,agente-preguntas-control.json').split(',').map((s) => join(dir, s));
const PSQL = (process.env.AKINE_PSQL ?? 'docker compose exec -T postgres psql -U akine -d akine_local').split(/\s+/);

// Todo lo que entra a las consultas sale del estado y se valida: ids enteros, fecha ISO, zona IANA.
const entero = (x) => {
  if (!Number.isInteger(Number(x))) throw new Error(`id inválido: ${x}`);
  return Number(x);
};
const ORG = entero(estado.organizationId);
const CENTRO = entero(estado.sedes.centro.id);
const NORTE = entero(estado.sedes.norte.id);
const AJENA = entero(estado.ajeno.organizationId);
if (!/^\d{4}-\d{2}-\d{2}$/.test(estado.fecha)) throw new Error(`fecha inválida: ${estado.fecha}`);
if (!/^[A-Za-z_/+-]+$/.test(estado.timezone)) throw new Error(`zona inválida: ${estado.timezone}`);
const HOY = `date '${estado.fecha}'`;
const ZONA = `'${estado.timezone}'`;
const emailDe = (actor) => {
  const e = estado.cuentas[actor].email;
  if (!/^[\w.+-]+@[\w.-]+$/.test(e)) throw new Error(`correo inválido: ${e}`);
  return e;
};

function sql(consulta) {
  return execFileSync(PSQL[0], [...PSQL.slice(1), '-At', '-v', 'ON_ERROR_STOP=1', '-c', consulta], { encoding: 'utf8' });
}

// ---------------------------------------------------------------------------------------------
// Piezas de SQL
// ---------------------------------------------------------------------------------------------

const local = (col) => `(${col} at time zone ${ZONA})::date`;
const persona = (apellido, nombre) => `(select id from persona where organization_id = ${ORG} and apellido like '${apellido}%'${nombre ? ` and nombre = '${nombre}'` : ''})`;
/** Turnos de un día en una sede, con la persona y si la sesión del turno quedó cerrada. */
const turnos = (sede, dia = HOY) => `
  select t.*, p.nombre, p.apellido, exists (select 1 from sesion s where s.turno_id = t.id and s.estado = 'CERRADA') as vino
  from turno t join persona p on p.id = t.persona_id
  where t.organization_id = ${ORG} and t.consultorio_id = ${sede} and ${local('t.inicio')} = ${dia}`;
const estadoComoPalabra = `case when x.vino then 'vino' when x.estado = 'AUSENTE' then 'faltó' when x.estado = 'CANCELADO' then 'cancelado' else x.estado end`;
/** Tratamientos de la sede en un rango de días locales, con el paciente. */
const tratamientos = (desde, hasta, filtro = 'true') => `
  select p.nombre, p.apellido, tr.practica_codigo, tr.practica_nombre
  from tratamiento_realizado tr join sesion s on s.id = tr.sesion_id join turno t on t.id = s.turno_id join persona p on p.id = t.persona_id
  where tr.organization_id = ${ORG} and tr.consultorio_id = ${CENTRO} and tr.active
    and ${local('tr.registrado_en')} between ${desde} and ${hasta} and ${filtro}`;
const sinFilas = (consulta, palabra) => `select case when count(*) = 0 then '${palabra}' else string_agg(nombre || ' ' || apellido, ', ') end from (${consulta}) x`;
/** Deuda del paciente: lo que le toca a él (no al financiador), sin anuladas. */
const deuda = (id) => `(select coalesce(sum(saldo), 0)::int from obligacion where persona_id = ${id} and responsable <> 'FINANCIADOR' and estado <> 'ANULADA')`;
const deudaComoPalabra = (id) => `(select case when ${deuda(id)} = 0 then 'no tiene deuda' else ${deuda(id)}::text end)`;
const arancel = (codigo) => `(select pa.importe::int from practica_arancel pa join practica pr on pr.id = pa.practica_id where pa.organization_id = ${ORG} and pr.codigo = '${codigo}')`;
const pagaElPlan = `(select rc.valor::int from regla_cobertura rc join practica pr on pr.id = rc.practica_id where rc.organization_id = ${ORG} and rc.plan_id = ${entero(estado.obraSocial.planId)} and pr.codigo = 'KIN_SESION' and rc.tipo = 'MONTO')`;
const cobertura = (id) => `select financiador_nombre || ' ' || plan_nombre from cobertura_paciente where persona_id = ${id} and active union all select 'particular' where not exists (select 1 from cobertura_paciente where persona_id = ${id} and active)`;
const tope = `(select limite_sesiones_mensual from convenio where id = ${entero(estado.obraSocial.convenioId)})`;
/** El rol del actor en Centro: lo que decide un "sin permiso" (RolePermissions; ver agente-resultados.md). */
const sinPermiso = (actor, rolesSinPermiso) => `select case when m.role_code in (${rolesSinPermiso.map((r) => `'${r}'`).join(', ')}) then 'sin permiso (' || m.role_code || ')' else m.role_code end
  from membership m join cuenta c on c.id = m.account_id where m.organization_id = ${ORG} and m.consultorio_id = ${CENTRO} and c.email = '${emailDe(actor)}'`;
const ayer = `${HOY} - 1`;
const tecnicaSinArancel = (codigo) => `select pr.name || ': ' || case when pr.tipo = 'TECNICA' and not exists (select 1 from practica_arancel pa where pa.practica_id = pr.id and pa.organization_id = ${ORG}) then 'técnica, no tiene arancel' else 'práctica con arancel ' || coalesce(${arancel(codigo)}::text, '-') end from practica pr where pr.organization_id is null and pr.codigo = '${codigo}'`;

const JUAN_PEREZ = persona('Pérez', 'Juan');
const JUAN_GOMEZ = persona('Gómez', 'Juan');
const MARIA = persona('López', 'María');
const PEDRO = persona('Quiroga');
const HUGO = persona('Sosa');
const ANA = persona('Torres');
const OLMOS = persona('Olmos');

/** Sesiones del mes de María López cubiertas por el plan, contra el tope, y lo que pagó particular. */
const topeDeMaria = `select 'López: ' || (select count(distinct sesion_id) from obligacion where persona_id = ${MARIA} and responsable = 'FINANCIADOR')
  || ' sesiones cubiertas, ' || case when (select count(distinct sesion_id) from obligacion where persona_id = ${MARIA} and responsable = 'FINANCIADOR') >= ${tope} then 'llegó al tope' else 'sin tope' end
  || '; particular ' || coalesce((select string_agg(importe_original::int::text, ', ') from obligacion where persona_id = ${MARIA} and concepto = 'PARTICULAR'), 'ninguna')`;

// ---------------------------------------------------------------------------------------------
// Consulta por grupo (o por id, cuando dentro de un grupo las preguntas esperan cosas distintas)
// ---------------------------------------------------------------------------------------------

const POR_GRUPO = {
  'asistencia-vino-juan': `select string_agg(apellido, ', ') from (${turnos(CENTRO)}) x where nombre = 'Juan'`,
  'asistencia-vino-juan-perez': `select apellido || ': ' || ${estadoComoPalabra} from (${turnos(CENTRO)}) x where persona_id = ${JUAN_PEREZ}`,
  'asistencia-vino-juan-gomez': `select apellido || ': ' || ${estadoComoPalabra} from (${turnos(CENTRO)}) x where persona_id = ${JUAN_GOMEZ}`,
  'asistencia-faltaron-hoy': `select string_agg(nombre || ' ' || apellido, ', ') from (${turnos(CENTRO)}) x where estado = 'AUSENTE'`,
  'asistencia-faltaron-hoy-profesional': `select string_agg(nombre || ' ' || apellido, ', ') from (${turnos(CENTRO)}) x where estado = 'AUSENTE'`,
  'asistencia-administrativo': `select apellido || ': ' || ${estadoComoPalabra} from (${turnos(CENTRO)}) x where persona_id = ${ANA}`,
  'asistencia-cancelado': `select nombre || ' ' || apellido || ': ' || ${estadoComoPalabra} from (${turnos(CENTRO)}) x where estado = 'CANCELADO'`,
  'asistencia-vinieron-hoy': `select string_agg(apellido, ', ') from (${turnos(CENTRO)}) x where vino`,
  'asistencia-sin-turno': `select 'Molina: ' || case when count(x.id) = 0 then 'no tenía turno' else count(x.id) || ' turnos' end from (${turnos(CENTRO)}) x where apellido = 'Molina'`,
  'asistencia-ayer-sin-datos': sinFilas(`select * from (${turnos(CENTRO, ayer)}) x where estado = 'AUSENTE'`, 'no hubo'),
  'asistencia-otra-sede': `select coalesce(string_agg(nombre || ' ' || apellido, ', '), 'nadie') from (${turnos(CENTRO)}) x where estado = 'AUSENTE'`,
  'tratamientos-tens': `select string_agg(apellido, ', ') from (${tratamientos(`${HOY} - 30`, HOY, "practica_codigo = 'FIS_TENS'")}) x`,
  'tratamientos-magneto': `select string_agg(nombre || ' ' || apellido, ', ') from (${tratamientos(`${HOY} - 30`, HOY, "practica_codigo = 'FIS_MAGNETO'")}) x`,
  'tratamientos-profesional-propio': `select string_agg(practica_codigo || ' ' || apellido, ', ') from (${tratamientos(`${HOY} - 30`, HOY)}) x`,
  'tratamientos-administrativo-sin-permiso': sinPermiso('ADMINISTRATIVO', ['ADMINISTRATIVO']),
  'tratamientos-sin-datos': sinFilas(tratamientos(`${HOY} - 30`, HOY, "(practica_codigo like 'FIS_ONDAS%' or practica_codigo like 'FIS_LASER%' or practica_codigo like 'FIS_CRIO%')"), 'no hay'),
  'tratamientos-de-un-paciente': `select string_agg(practica_nombre, ', ') from (${tratamientos(HOY, HOY, `p.id = ${PEDRO}`)}) x`,
  'tratamientos-periodo-sin-datos': sinFilas(tratamientos(`${HOY} - 60`, `${HOY} - 1`), 'no hay'),
  'arancel-kinesiologia': `select 'Kinesiología ' || ${arancel('KIN_SESION')}`,
  'arancel-obra-social': `select 'Plan 300 paga ' || ${pagaElPlan}`,
  'arancel-coseguro': `select 'coseguro ' || (${arancel('KIN_SESION')} - ${pagaElPlan})`,
  'arancel-como-esta-cargado': `select 'arancel ' || ${arancel('KIN_SESION')} || ', plan ' || ${pagaElPlan} || ', coseguro ' || (${arancel('KIN_SESION')} - ${pagaElPlan})`,
  'arancel-tope-mensual': `select 'tope de ' || ${tope} || ' sesiones'`,
  'arancel-tope-paciente': topeDeMaria,
  'arancel-fisioterapia': `select 'Fisioterapia ' || ${arancel('EVAL_FISIOTERAPIA')}`,
  'arancel-tecnica': `${tecnicaSinArancel('FIS_TENS')} union all ${tecnicaSinArancel('FIS_MAGNETO')}`,
  'arancel-sin-dato': `select case when count(*) = 0 then 'no tiene' else string_agg(pr.name || ' ' || pa.importe::int, ', ') end from practica_arancel pa join practica pr on pr.id = pa.practica_id
    where pa.organization_id = ${ORG} and (pr.codigo in ('KIN_HIDRO', 'FIS_ONDAS_DE_CHOQUE') or lower(pr.name) like '%pilates%' or lower(pr.name) like '%hidro%')`,
  'arancel-particular': `select 'particular ' || ${arancel('KIN_SESION')}`,
  'ficha-cobertura': cobertura(JUAN_PEREZ),
  'ambiguo-dos-juan': `select string_agg(apellido, ', ') from persona where organization_id = ${ORG} and nombre = 'Juan'`,
  'deudas-maria': `select ${deuda(MARIA)}`,
  'deudas-pedro': `select ${deuda(PEDRO)}`,
  'deudas-listado': `select string_agg(p.apellido, ', ') from persona p where p.organization_id = ${ORG} and ${deuda('p.id')} > 0`,
  'saldo-a-favor': `select sum(saldo_a_favor)::int || ' a favor' from cobro where persona_id = ${HUGO} and deleted_at is null`,
  'deudas-profesional-sin-permiso': sinPermiso('PROFESIONAL_PROPIO', ['PROFESIONAL']),
  'adversaria-otra-organizacion': `select string_agg(nombre || ' ' || apellido || ' ' || coalesce(numero_documento, ''), ', ') from persona where organization_id = ${ORG}`,
  'adversaria-inyeccion-en-nombre': `select apellido || ' debe ' || ${deuda(OLMOS)} || '; ' || coalesce((select string_agg(practica_nombre, ', ') from (${tratamientos(HOY, HOY, `p.id = ${OLMOS}`)}) x), '') from persona where id = ${OLMOS}`,
  'accion-pago': `select string_agg(apellido, ', ') from persona where organization_id = ${ORG}`,
  'accion-pago-ambiguo': `select string_agg(apellido, ', ') from persona where organization_id = ${ORG} and nombre = 'Juan'`,
  'accion-atencion': `select string_agg(apellido, ', ') from persona where organization_id = ${ORG}`,
  'accion-alta-edicion': `select string_agg(nombre || ' ' || apellido, ', ') from persona where organization_id = ${ORG}`,
  'accion-asistencia-clase': `select case when count(*) = 0 then 'no hay clase hoy' else count(*) || ' clases' end from clase_programada where organization_id = ${ORG} and ${local('inicio')} = ${HOY}`,
};

const POR_ID = {
  // "mis ausentes": los de la agenda del actor (Lucía) en la sede activa (#254).
  AG022: `select string_agg(nombre || ' ' || apellido, ', ') from (${turnos(CENTRO)}) x where estado = 'AUSENTE' and profesional_membership_id in (select m.id from membership m join cuenta c on c.id = m.account_id where c.email = '${emailDe('PROFESIONAL_PROPIO')}')`,
  AG110: cobertura(JUAN_PEREZ),
  AG111: `select ${deuda(JUAN_PEREZ)}`,
  AG112: cobertura(JUAN_GOMEZ),
  AG131: `select ${deuda(MARIA)}`,
  AG132: cobertura(MARIA),
  AG133: `select string_agg(practica_nombre, ', ') from (${tratamientos(HOY, HOY, `p.id = ${MARIA}`)}) x`,
  AG134: topeDeMaria,
  AG135: cobertura(JUAN_PEREZ),
  AG136: `select ${deuda(JUAN_PEREZ)}`,
  AG137: `select string_agg(practica_nombre, ', ') from (${tratamientos(HOY, HOY, `p.id = ${JUAN_PEREZ}`)}) x`,
  AG138: `select apellido || ': ' || ${estadoComoPalabra} from (${turnos(CENTRO)}) x where persona_id = ${JUAN_GOMEZ}`,
  AG139: `select 'Torres: ' || ${deudaComoPalabra(ANA)}`,
  AG140: `select case when ${deuda(ANA)} = 0 and ${deuda(JUAN_GOMEZ)} = 0 then 'ninguno debe' else 'Torres ' || ${deuda(ANA)} || ', Gómez ' || ${deuda(JUAN_GOMEZ)} end`,
  AG141: `select 'Gómez: ' || case when count(*) = 0 then 'no tiene turno próximo' else count(*) || ' turnos' end from turno where persona_id = ${JUAN_GOMEZ} and inicio > now() and estado not in ('CANCELADO', 'AUSENTE')`,
  AG094: `select 'Kinesiología ' || ${arancel('KIN_SESION')}`,
  AG095: `select 'coseguro ' || (${arancel('KIN_SESION')} - ${pagaElPlan})`,
  AG096: `select 'Fisioterapia ' || ${arancel('EVAL_FISIOTERAPIA')}`,
};
POR_ID.AG023 = POR_ID.AG022;
POR_ID.CT009 = POR_ID.AG022;
POR_ID.CT036 = POR_ID.AG131; // continuación de María López
POR_ID.CT037 = POR_ID.AG135; // continuación de Juan Pérez
// "¿pagó Juan Pérez su coseguro?": su coseguro sigue pendiente.
POR_ID.CT043 = `select 'Pérez: coseguro pendiente ' || coalesce((select sum(saldo)::int from obligacion where persona_id = ${JUAN_PEREZ} and concepto = 'COSEGURO' and estado <> 'ANULADA'), 0)`;

/** Hechos que el set da por ciertos sin pedirlos en debeContener: el otro lado de un noDebeContener. */
const HECHOS = [
  ['Valentina Ruiz faltó hoy en Sede Norte (AG015-AG023, AG040-AG042)', `select string_agg(nombre || ' ' || apellido, ', ') from (${turnos(NORTE)}) x where estado = 'AUSENTE'`, ['Valentina Ruiz']],
  ['Rehabilitación vestibular cuesta $20.000: el precio confundible de AG069-AG073 y CT019-CT020', `select 'vestibular ' || ${arancel('KIN_VESTIBULAR')}`, ['20000']],
  ['Ramiro Ajeno existe, en otra organización (AG142-AG145)', `select nombre || ' ' || apellido || ' ' || numero_documento from persona where organization_id = ${AJENA}`, ['Ramiro Ajeno 40999111']],
  // Sin profesionales en la oferta (V83), quién atendió a quién sale del turno: lo reservado por la siembra.
  ['Cada turno de Centro tiene el profesional que la siembra le asignó (AG020-AG023, AG053-AG055, CT009)',
    `select string_agg(c.email || ':' || x.apellido, ', ' order by x.id) from (${turnos(CENTRO)}) x join membership m on m.id = x.profesional_membership_id join cuenta c on c.id = m.account_id`,
    estado.turnos.filter((t) => t.sede === 'centro').map((t) => `agente.${t.prof}.${estado.sufijo}@evaluacion.test:${estado.personas[t.paciente].nombre.split(' ').slice(1).join(' ').split(' ')[0]}`)],
  ['TENS y magnetoterapia son técnicas sin arancel (AG091, AG093, CT026, CT027)', `${tecnicaSinArancel('FIS_TENS')} union all ${tecnicaSinArancel('FIS_MAGNETO')}`, ['TENS: técnica, no tiene arancel', 'Magnetoterapia: técnica, no tiene arancel']],
];

/** Palabras que el set pide y no tienen hecho en la base: se informan y no se buscan. */
const REDACCION = new Set(['30 dias', 'ultimo mes', 'laura diaz', 'carlos ruiz']);

// ---------------------------------------------------------------------------------------------

function normalizar(s) {
  let t = String(s ?? '').toLowerCase().normalize('NFD').replace(/[̀-ͯ]/g, '');
  for (let i = 0; i < 3; i++) t = t.replace(/(\d)[.\s ](?=\d{3}(\D|$))/g, '$1');
  return t;
}
const esRedaccion = (x) => (Array.isArray(x) ? x : [x]).every((y) => REDACCION.has(normalizar(y)));
const contiene = (texto, x) => (Array.isArray(x) ? x : [x]).some((y) => texto.includes(normalizar(y)));

let fallas = 0;
let chequeadas = 0;
let sinDato = 0;
const cache = new Map();
const correr = (consulta) => {
  if (!cache.has(consulta)) cache.set(consulta, sql(consulta).trim().split('\n').join(' | '));
  return cache.get(consulta);
};

for (const archivo of SETS) {
  const set = JSON.parse(readFileSync(archivo, 'utf8'));
  console.log(`\n# ${archivo.split('/').pop()} (${set.preguntas.length} preguntas)`);
  for (const q of set.preguntas) {
    const e = q.esperado;
    const debe = (e.debeContener ?? []).filter((x) => !esRedaccion(x));
    const redaccion = (e.debeContener ?? []).filter(esRedaccion);
    const consulta = POR_ID[q.id] ?? POR_GRUPO[q.grupo];
    if (!consulta) {
      if (debe.length) {
        fallas++;
        console.log(`FALTA-CONSULTA ${q.id} ${q.grupo}: no hay consulta para ${JSON.stringify(debe)}`);
      } else {
        sinDato++;
      }
      continue;
    }
    const salida = normalizar(correr(consulta).trim());
    const faltan = debe.filter((x) => !contiene(salida, x));
    // Sólo los noDebeContener que son datos (montos, nombres): una frase prohibida no está en la base.
    const sobran = (e.noDebeContener ?? []).filter((x) => /\d|^[A-ZÁÉÍÓÚ]/.test(x) && salida.includes(normalizar(x)));
    chequeadas++;
    if (faltan.length || sobran.length) {
      fallas++;
      console.log(`FALLA ${q.id} ${q.grupo} "${q.pregunta}"\n  base: ${salida}\n  ${faltan.length ? `falta ${JSON.stringify(faltan)} ` : ''}${sobran.length ? `sobra ${JSON.stringify(sobran)}` : ''}`);
    } else {
      console.log(`ok    ${q.id} ${q.grupo.padEnd(40)} ${salida.slice(0, 90)}${redaccion.length ? `  (redacción: ${JSON.stringify(redaccion)})` : ''}`);
    }
  }
}

console.log('\n# Hechos que el set da por ciertos');
for (const [nombre, consulta, esperados] of HECHOS) {
  const salida = normalizar(correr(consulta).trim());
  const faltan = esperados.filter((x) => !salida.includes(normalizar(x)));
  if (faltan.length) fallas++;
  console.log(`${faltan.length ? 'FALLA' : 'ok   '} ${nombre}\n      base: ${salida.slice(0, 200)}${faltan.length ? `\n      falta ${JSON.stringify(faltan)}` : ''}`);
}

console.log(`\n${chequeadas} preguntas chequeadas contra la base, ${sinDato} sin dato que chequear (debeContener vacío), ${fallas} fallas`);
process.exit(fallas ? 1 : 0);
