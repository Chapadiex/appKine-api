# #254 — Alcance de sede del asistente

Decisión del usuario, 05/12/2026: el asistente consulta la organización y sede activas.
Si la cuenta tiene acceso a otra sede, debe cambiar de contexto mediante el selector existente;
el backend vuelve a evaluar sus permisos allí. No se incorpora una consulta multisede desde el chat.

Trazabilidad: RN-M01-001 y RN-M01-003 (tenant y membership), RF-M09-002
(antecedentes), RN-M09-001/002 (HC y casos separados), ADR-0010 (HC organizacional).
La restricción corresponde al canal asistente; se conserva la consulta clínica transversal
prevista por ADR-0010 en los servicios y pantallas clínicos.

## Diseño y alcance

- V80 reemplaza `asistente_sql.casos`, `clinico_casos`, `clinico_planes` y
  `clinico_antecedentes`. Organización y sede vienen de la transacción del ejecutor;
  el modelo no fija estos parámetros. Las vistas conservan `security_barrier`.
- Casos y planes pertenecen a la sede de la oferta del caso (`oferta_consultorio_id`).
  Un caso de otra sede no aparece aunque el paciente tenga casos en ambas.
- Los antecedentes siguen siendo comunes a la HC. Se muestran solamente para pacientes con
  caso de esa sede, sesión local no borrada o turno local no borrado en estado RESERVADO/CONFIRMADO.
  Un caso cerrado conserva el vínculo histórico. No se atribuye al antecedente una sede de origen.
  Un turno vincula al paciente; no se presenta como una atención realizada.
- `casos_persona` filtra el resultado autorizado por la misma sede antes de limitar o contar filas.
  `ficha_paciente` delega en esa herramienta. `practicas_aplicadas` ya delega en consultas por sede.
- La herramienta SQL revalida disponibilidad/permisos al ejecutar, incluso fuera del catálogo.
  Conserva `asistente:sql`, `hc:read` sin recorte y la auditoría clínica existentes.
- El prompt y el manual indican cambiar de contexto para consultar otra sede. La protección
  efectiva reside en el backend y en las vistas, no depende de que el modelo obedezca el prompt.

V80 es nueva: no modifica migraciones aplicadas. V78 corresponde a correcciones de vistas en
otra rama local y V79 a #255. Las columnas `origen`, `revisado_en`, `zona` y `anio` de antecedentes se mantienen
al final para permitir reemplazar también la forma de vista prevista por V78.
Antes de publicar ramas en un orden distinto se deben ordenar sus migraciones: Flyway no ejecuta
por defecto una V78/V79 que llegue después de V80 ya aplicada. Esta rama no requiere código de #255.

## Revisión adversarial del diseño

1. **Ownership:** no hay tablas nuevas ni escrituras clínicas; se acotan proyecciones de lectura
   existentes de `assistant`. Los servicios públicos de `clinical` mantienen su política.
2. **Ciclos:** no se agregan dependencias entre módulos. Se verifica `ModuleArchitectureTest`.
3. **Tenant:** las cuatro vistas filtran organización y sede. Los joins comprueban organización
   además del ID. El ejecutor usa contexto del actor y parámetros locales a la transacción.
4. **Reglas maestras:** HC organizacional, caso por oferta y sesión por sede siguen separados.
   El vínculo por turno no implica atención ni crea un antecedente local.
5. **Baja lógica:** no hay borrado físico ni migración de datos; se excluyen historias,
   antecedentes, sesiones y turnos borrados. Cancelar un turno elimina ese vínculo de acceso.
6. **Contrato:** no cambia OpenAPI ni los DTO; se restringe el conjunto de resultados al alcance
   acordado. Las cuatro columnas adicionales de la vista ya existen en el modelo de antecedentes.
7. **Ruta crítica:** usa selector de contexto, permisos, auditoría, vistas y herramientas existentes.
8. **Caso adverso:** misma cuenta y mismo paciente en dos sedes, SELECT sin WHERE o con el ID de
   un caso ajeno, y conexión reciclada. Las vistas eliminan las filas ajenas antes del agregado;
   cambiar de sede requiere otro contexto autorizado, y el contexto SQL termina con la transacción.

## Validación

`AsistentePorSedeIT` aplica las migraciones en PostgreSQL 18/pgvector y usa el ejecutor real
con un pool de una conexión. Comprueba consultas sin WHERE, agregados, IDs de otra sede,
ausencia de contexto SQL residual, organización ajena, antecedentes compartidos, vínculos por
turno/sesión y bajas lógicas. Todos los datos son sintéticos.

Las pruebas unitarias verifican denegación por permiso en la sede activa, contexto incompleto,
parámetros de sede ignorados y que ni filas ni avisos de truncamiento revelen casos ajenos.
Se incluyen las pruebas existentes del validador SQL, lector, ficha, manual y arquitectura.
La corrida local es acotada; la cobertura global y la suite completa corresponden al CI.

Resultado local: **57 pruebas unitarias y 9 de integración, sin fallos**. Se ejecutaron con
`~/.local/bin/tpi-limited`, JaCoCo desactivado para la selección acotada y un solo proceso de IT.
La integración verificó también el reemplazo de antecedentes con las nueve columnas de V78.
No se ejecutó una evaluación de modelo: estas pruebas comprueban la protección del dato aun
cuando el modelo omita el filtro o solicite un ID de otra sede.

Comandos reproducibles:

```sh
~/.local/bin/tpi-limited ./mvnw -o verify \
  -Dtest='ModuleArchitectureTest,ConsultaSqlHerramientaTest,CasosEnElAsistenteTest,JdbcLectorDeVistasTest,FichaPacienteTest,CargadorDelManualTest,ValidadorDeSqlTest,PracticasAplicadasEnElAsistenteTest' \
  -Dit.test=AsistentePorSedeIT -Djacoco.skip=true -Dakine.it.procesos=1
```

La última ejecución de integración fue `test-compile failsafe:integration-test failsafe:verify`
con los mismos parámetros de IT, después de corregir nombres duplicados en los datos sintéticos.
Publicación, CI y despliegue pendientes.
