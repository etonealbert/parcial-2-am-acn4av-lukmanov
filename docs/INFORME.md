# Informe del final de Aplicaciones Móviles

| | |
| --- | --- |
| Aplicación | AlberTUP |
| Institución | Escuela Da Vinci |
| Docente | Sergio Medina |
| Alumno | Albert Lukmanov |

## Idea de la aplicación

AlberTUP permite registrar el entrenamiento de flexiones y dominadas, conservar el historial y consultar una guía de técnica. El progreso diario, la racha y los récords se calculan con las series registradas. La cuenta permite recuperar la meta y las series en otros dispositivos.

## Pantallas

### Inicio

Muestra la fecha, la racha, las repeticiones y series del día, el avance de la meta y los récords personales. Los accesos de cada ejercicio abren su guía. También se puede abrir **Historial**, **Ajustes** o **Registrar serie**. Al tocar una serie del día se abre en modo edición. Los totales y las filas se actualizan después de guardar, deshacer o recibir cambios de Firestore.

![Mockup de Inicio](mockups/01-inicio.svg)

### Registrar o editar una serie

Se elige flexiones o dominadas y se ingresa una cantidad de 1 a 200 repeticiones. Los botones de incremento, decremento y valores rápidos completan el campo. La app solicita confirmación para valores inusuales. En edición carga la serie por su ID, conserva su fecha de entrenamiento y permite eliminarla con confirmación. Guardar devuelve el resultado a la pantalla de origen y muestra feedback localizado.

![Mockup de Registrar serie](mockups/02-registrar-serie.svg)

### Historial

Agrupa las series por día, muestra totales y permite filtrar por ejercicio. Cada fila admite edición y eliminación. Al eliminar, **Deshacer** recupera la misma serie y su UUID, incluso si Firestore ya confirmó la eliminación. Se muestra un estado vacío con acceso al registro cuando corresponde.

![Mockup de Historial](mockups/03-historial.svg)

### Guía de ejercicio

Muestra una ilustración, músculos trabajados, técnica, errores frecuentes y progresiones. Recibe el identificador de ejercicio y presenta sus estadísticas y accesos para registrar una serie o abrir el historial filtrado. Retrofit y Gson consultan MediaWiki y Glide carga la foto de Wikimedia Commons. La sección muestra créditos y enlaces, una copia guardada cuando existe y un estado de carga o error con reintento.

![Mockup de Guía de ejercicio](mockups/04-guia-ejercicio.svg)

### Ajustes

Permite elegir español, inglés o el idioma del sistema, y tema claro, oscuro o del sistema. La meta diaria se puede cambiar de 10 a 1000 repeticiones y el progreso de Inicio usa la meta vigente. Con una sesión activa, la meta pertenece al perfil de Firestore. Los cambios de ajustes muestran un Toast. **Gestionar cuenta** abre Cuenta con el estado de sesión visible.

![Mockup de Ajustes](mockups/05-ajustes.svg)

### Cuenta

La pantalla permite crear una cuenta o iniciar sesión con correo y contraseña. Valida campos, muestra el progreso y confirma los resultados. Con una sesión activa presenta el correo, la meta de la cuenta, el estado de Firestore y el botón para cerrar sesión. Cuando corresponde ofrece reintentar la sincronización o importar las series registradas en el dispositivo antes del inicio de sesión. El detalle de configuración y el recorrido de comprobación están en [Firebase](FIREBASE.md).

![Mockup de Cuenta](mockups/06-cuenta-nube.svg)

## Navegación y persistencia

![Flujo de navegación](mockups/00-flujo-navegacion.svg)

El recorrido principal es **Inicio → Registrar serie → Guardar → Inicio**. Guía envía el ejercicio al formulario y puede iniciar Historial con un filtro. Inicio e Historial envían el identificador SQLite al editor. Las Activities escriben los extras con `Intent.putExtra` y los leen con `getIntent().getStringExtra` o `getIntent().getLongExtra`. El formulario devuelve la acción y los datos de la serie con la API de resultados de Activity.

- **SQLite** almacena las series y sus revisiones pendientes por usuario. Inicio, Historial y Guía consultan los datos locales, reciben cambios del repositorio y recalculan sus vistas. Las preferencias del dispositivo guardan el tema y la meta sin sesión, y AppCompat persiste el idioma.
- **Firebase Auth** mantiene la sesión con correo y contraseña. **Firestore** guarda la meta en `users/{uid}` y las series en `users/{uid}/sets/{uuid}`. Las lecturas del servidor incorporan perfiles, altas, ediciones y eliminaciones al almacenamiento local. Las escrituras pendientes persisten aunque se cierre la app.
- **XML y Material Components** definen `ConstraintLayout`, `LinearLayout` en ambas orientaciones, `Button` y `TextView`. Los listeners conectan botones, filas, selectores y otros controles. Los textos y plurales, colores y dimensiones provienen de recursos, con inglés por defecto y español en `values-es`.
- **Arquitectura Java 11** con Activities en `ui.activity`, historial en `ui.adapter`, formatos e insets en `ui.util`, modelos en `model`, reglas de entrenamiento en `domain`, persistencia en `data`, Firebase en `cloud` y MediaWiki en `network`.

## Verificación y entrega

Los mockups representan el diseño de las pantallas. Los [videos existentes](videos/) corresponden al parcial anterior. La comprobación de esta versión con el proyecto Firebase de la entrega está detallada en el [guion de Firebase](FIREBASE.md#comprobación-para-la-entrega).

Para verificar desde CLI, usá JDK 17 y Android SDK API 36. Desde `albertup/` ejecutá `./gradlew testDebugUnitTest lintDebug`. Las pruebas unitarias cubren rangos de repeticiones, estadísticas y mapeo de MediaWiki.

Revisá con el docente el nombre del repositorio, los integrantes y el formato de entrega. Invitá a `sergiomedinaio`, grabá los recorridos actualizados y subí el PDF a DvPanel con 24 horas de anticipación al examen.

## Fuentes

- Artículos y extractos bajo CC BY-SA 4.0. [Flexión de codos](https://es.wikipedia.org/wiki/Flexi%C3%B3n_de_codos), [Dominada](https://es.wikipedia.org/wiki/Dominada), [Push-up](https://en.wikipedia.org/wiki/Push-up), [Pull-up](https://en.wikipedia.org/wiki/Pull-up)
- Contenido recibido de la [API de MediaWiki](https://www.mediawiki.org/wiki/API:Main_page).
- Fotos acreditadas en la app. Adewuyi Israel, CC BY-SA 4.0, [Push-up session.jpg](https://commons.wikimedia.org/wiki/File:Push-up_session.jpg). Cpl. C.J. Yard, USMC, dominio público, [Marine Pull-ups.jpg](https://commons.wikimedia.org/wiki/File:Marine_Pull-ups.jpg).
- Iconos de [Material Icons](https://fonts.google.com/icons), Apache 2.0. Las ilustraciones de entrenamiento son propias.
