# AlberTUP

App Android para registrar series de **flexiones de brazos** y **dominadas**. Muestra la meta diaria, la racha, los récords, el historial editable y guías con contenido de Wikipedia. Proyecto del **Final de Aplicaciones Móviles** de Escuela Da Vinci.

![Mockup de Inicio](docs/mockups/01-inicio.svg)

## Requisitos del final

- [x] **Firebase Authentication.** Crear cuenta, iniciar y cerrar sesión con correo y contraseña desde **Ajustes → Gestionar cuenta**. Cuenta muestra la sesión y el estado de sincronización.
- [x] **Firestore.** Lectura y escritura de la meta en `users/{uid}`. Alta, consulta, edición y eliminación de series en `users/{uid}/sets/{uuid}`, con sincronización automática y almacenamiento local en SQLite.
- [x] **Layouts XML e interacción.** `ConstraintLayout` como contenedor de las pantallas, `LinearLayout` vertical y horizontal, `Button` y `TextView`. Los controles actualizan listas, totales y estados visibles.
- [x] **Navegación y datos.** Los `Intent` transportan el ejercicio, el filtro o el ID de serie. La pantalla de registro devuelve el resultado al volver.
- [x] **Feedback.** Toasts de operaciones y errores, con Snackbar y **Deshacer** al crear o eliminar series.
- [x] **Recursos.** Texto y plurales en inglés y español, más colores y dimensiones reutilizables.
- [x] **Contenido en línea.** Retrofit y Gson para Wikipedia, Glide para fotos de Wikimedia Commons, créditos, carga, reintento y copia local del texto.
- [x] **Organización.** Activities, adaptador, utilidades de UI, modelos, repositorio SQLite, sincronización y capa de red en paquetes separados.

## Configuración y compilación

1. Seguí la [configuración de Firebase](docs/FIREBASE.md) para registrar `com.example.albertup`, descargar `albertup/app/google-services.json`, habilitar Email/Password y publicar las reglas.
2. Con JDK 17 y Android SDK API 36, entrá en `albertup/` y ejecutá `./gradlew testDebugUnitTest lintDebug`. La app usa Java 11 y requiere Android 7.0 (API 24) o superior.
3. Para verificar el flujo del final con el proyecto Firebase configurado, seguí el [guion de comprobación](docs/FIREBASE.md#comprobación-para-la-entrega).

El repositorio incluye [una plantilla de configuración](albertup/app/google-services.json.example). Una compilación desde el repositorio sin el archivo real muestra las instrucciones de configuración en **Cuenta** y permite comprobar las pantallas y el almacenamiento local.

## Informe y videos

- [Informe del final](docs/INFORME.md) con el recorrido de las seis pantallas, los mockups y la persistencia.
- [Recorrido de la versión del parcial](docs/videos/albertup-walkthrough.mp4).
- [Respaldo en la versión del parcial](docs/videos/firebase-backup.mp4). Este video histórico muestra el flujo anterior de respaldo manual. El guion de entrega de esta versión incluye registro, inicio de sesión y CRUD sincronizado en Firestore.
