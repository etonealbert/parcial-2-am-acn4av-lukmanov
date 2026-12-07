# Firebase en AlberTUP

**Cuenta** usa Firebase Authentication para registrar, iniciar y cerrar sesión con correo y contraseña. La meta diaria de la cuenta y las series se sincronizan automáticamente con Cloud Firestore. [Lista de requisitos del final](../README.md#requisitos-del-final)

## Configuración del proyecto

1. Creá o abrí el proyecto en [Firebase Console](https://console.firebase.google.com/).
2. Registrá una app Android con el paquete `com.example.albertup`. Descargá el archivo generado para esa app y guardalo como `albertup/app/google-services.json`. El archivo real está excluido de Git. [Configuración oficial de Firebase para Android](https://firebase.google.com/docs/android/setup)
3. En **Authentication → Sign-in method**, habilitá **Email/Password**. [Autenticación con correo y contraseña](https://firebase.google.com/docs/auth/android/password-auth)
4. Creá o abrí la base **Firestore Database** predeterminada. En **Rules**, pegá y publicá [`firebase/firestore.rules`](../firebase/firestore.rules). Las reglas requieren un UID autenticado que coincida con la ruta y validan el tipo y rango de los campos.
5. Recompilá desde `albertup/`. En **Ajustes → Gestionar cuenta** aparece el formulario de correo y contraseña.

La [plantilla `google-services.json.example`](../albertup/app/google-services.json.example) documenta la estructura y el paquete. Gradle aplica el plugin de Google Services si el archivo `google-services.json` existe en el módulo `app` y no conserva los marcadores `REPLACE_WITH_` de la plantilla. Con los valores de ejemplo o sin archivo, la compilación funciona y Cuenta ofrece los pasos de configuración. Usá el archivo real de Firebase Console para la entrega. [Configuración del plugin](https://firebase.google.com/docs/android/google-services-plugin-and-file)

## Datos y sincronización

| Ruta | Información | Flujo |
| --- | --- | --- |
| `users/{uid}` | `dailyGoal`, entero de 10 a 1000 | La app lee el perfil al iniciar sesión, crea la meta si falta y la actualiza al cambiarla en Ajustes. Conserva los campos de resumen guardados por la versión anterior. |
| `users/{uid}/sets/{uuid}` | `exerciseId`, `reps`, `performedAt` y `updatedAt` | Cada serie utiliza el mismo UUID al crear, editar o deshacer. La consulta de la colección importa cambios remotos y actualiza SQLite. La eliminación quita el documento de Firestore. |

La interfaz consulta SQLite. Guardar, editar, eliminar o deshacer modifica el historial local de inmediato y registra la revisión pendiente en la misma transacción cuando corresponde. Una eliminación queda oculta en SQLite hasta la confirmación del servidor. Al conectar, la app envía lotes, retira las revisiones confirmadas y vuelve a consultar el servidor. Una confirmación anterior no descarta una edición posterior. Si dos dispositivos cambian la misma serie, prevalece la última escritura que acepta Firestore. [Escrituras por lotes](https://firebase.google.com/docs/firestore/manage-data/transactions)

Cada cuenta mantiene su propio historial local. Al cerrar sesión se muestra el historial del dispositivo y las revisiones pendientes de la cuenta se retoman al volver a iniciar sesión con ella. La migración de SQLite conserva las series de la versión anterior en el historial del dispositivo. Con la cuenta sincronizada se pueden mover mediante **Importar series del dispositivo**, con confirmación. Si el UUID ya existe en la cuenta, se conserva la versión de la cuenta. Las series de un respaldo anterior se leen desde Firestore al iniciar sesión en esa cuenta.

Cuenta muestra si la sincronización está en curso, pendiente, al día o requiere reintento. Cuando falta conexión, los cambios quedan en SQLite y se sincronizan al recuperar conexión con la cuenta activa. Si Firestore rechaza la operación, comprobá la configuración y las reglas publicadas antes de usar **Reintentar sincronización**. El tema y el idioma se guardan en el dispositivo. [Metadatos de las consultas](https://firebase.google.com/docs/reference/android/com/google/firebase/firestore/SnapshotMetadata)

## Comprobación para la entrega

1. Creá una cuenta de prueba desde la app. Mostrá la sesión en Cuenta y el documento `users/{uid}` en Firestore Console. Cerrá sesión, probá una contraseña incorrecta y volvé a ingresar con la correcta.
2. Registrá una serie y comprobá el documento de `sets/{uuid}`. Editá las repeticiones y verificá que cambie ese mismo documento. Cambiá la meta en Ajustes y verificá `dailyGoal`.
3. Eliminá la serie. Esperá **Sincronización con Firestore al día** y comprobá que el documento desaparezca. En otra eliminación, usá **Deshacer** y verificá que vuelva el mismo UUID.
4. Con una segunda instalación, iniciá sesión con el mismo usuario y verificá la restauración de series y meta. Con una cuenta distinta, comprobá que se muestre su propio historial.
5. Con una sesión activa, desconectá la red, registrá o editá una serie y volvé a abrir la app. Reconectá el dispositivo y verificá el cambio en Firestore. Mostrá en el video los avisos de la app y el resultado en la consola.
