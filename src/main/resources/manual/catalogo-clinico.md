---
id: catalogo-clinico
titulo: Catálogo clínico
grupo: Actividades y prácticas
rutas: ["/catalogo", "/catalogo/:tipo", "/catalogo/mediciones", "/catalogo/nomencladores/:nomencladorId/vigencias"]
permisos: [catalogo:read]
relacionadas: [actividades-de-la-sede, coberturas, caso-clinico, atencion]
palabras: [especialidad, práctica, nomenclador, código, vigencia, medida, medición, examen físico, sentido de mejora, catálogo clínico]
---

## Para qué sirve

Es el vocabulario clínico del centro, en dos pestañas:

- **Prácticas**: lo que efectivamente se hace en una sesión. Es lo que los financiadores
  reconocen y pagan. Cada práctica cuelga de una especialidad (kinesiología, fonoaudiología,
  nutrición).
- **Mediciones**: las medidas del examen físico, con su unidad, su rango y su sentido de mejora.

La columna **De quien es** separa lo **De la plataforma** (lo mantiene AKINE, no se edita) de lo
**De este centro** (lo administrás vos desde la misma tabla).

## Tareas

### Dar de alta una práctica del centro

![El panel Nueva práctica de este centro, con el código, el nombre, la especialidad y el botón Dar de alta marcados](captura:catalogo-clinico/nueva-practica)

1. Entrá a :icono[servicios]: **Actividades y prácticas → Prácticas** y tocá :icono[agregar]: **Dar
   de alta una práctica de este centro**.
2. Escribí el **Código**. Es la clave estable: elegilo pensando que no se renombra.
3. Escribí el **Nombre**.
4. Elegí la **Especialidad** de la que cuelga. Solo aparecen las activas, de la plataforma y de tu
   centro.
5. Si querés, completá la **Descripción (opcional)**.
6. Tocá **Dar de alta**.

Con **Vigente desde (opcional)** en una fecha futura, la práctica queda activa pero no aparece en
los selectores hasta ese día.

### Buscar una práctica

1. Escribí el nombre o el código en **Buscar por nombre o código**.
2. En :icono[filtro]: **Filtros** elegí qué **Mostrar** (**Solo los activos**, **Solo los dados de
   baja** o **Todos**), **De quien** es y la **Especialidad**.

### Editar o dar de baja una práctica del centro

1. En la fila, tocá **Editar** para cambiar el nombre, la descripción o la vigencia, y tocá
   **Guardar cambios**. El código no se edita. Para que deje de vencer, marcá **Sacarle el fin de
   vigencia**.
2. Para darla de baja, tocá :icono[mas]: en la fila y elegí **Dar de baja**. Escribí el **Motivo de
   la baja** y confirmá con **Dar de baja**.

> [!importante]
> La baja no se deshace. Lo que ya se registró con esa práctica conserva su significado; si vuelve
> a hacer falta, se da de alta una nueva. Su código y su nombre quedan libres.

### Dar de alta una medida del examen físico

1. En la pestaña **Mediciones**, tocá :icono[agregar]: **Dar de alta una medida de este centro**.
2. Completá **Código**, **Nombre** y **Tipo de valor**. Si querés, contá **Cómo se toma
   (opcional)**. El código y el tipo no se cambian después.
3. Si es numérica o de escala, completá la **Unidad** y, si querés, **Mínimo (opcional)** y
   **Máximo (opcional)**.
4. Elegí el **Sentido de mejora**: **Mejora cuando sube** (un rango de movimiento) o **Mejora cuando
   baja** (el dolor).
5. Tocá **Guardar**.

Con el sentido de mejora cargado, la evolución del caso avisa cuando una medida va en contra. Sin
él, la serie se muestra pero no se califica. Para cambiar una medida del centro, tocá **Editar** en
su fila.

## Qué significa cada estado

- **Activo y vigente**: aparece en los selectores.
- **Activo, sin vigencia hoy**: está cargado pero hoy queda fuera de sus fechas; no aparece en los
  selectores.
- **Dado de baja**: queda como historia, con su motivo.

## Problemas comunes

- **«Ese código ya está en uso»** o **«Ese nombre ya está en uso»**: ya hay una práctica activa con
  ese dato. Buscala con **Mostrar → Todos**.
- **Una fila dice «La mantiene AKINE.»**: es de la plataforma. Se usa igual, pero no se edita ni se
  da de baja desde tu centro.
- **No veo el botón de alta**: tu cuenta solo puede consultar. Pedí permiso para administrar el
  catálogo a quien administra el centro.
