# Auditoría de seguridad y revisión de Play Protect

Fecha de auditoría: 10 de diciembre de 2026.

## Resultado

La etiqueta `Android:Evo-gen [Trj]` es una clasificación opaca de Play Protect. El código por sí solo no permite demostrar si fue falso positivo ni identificar la regla del detector. No se debe anunciar que está resuelta hasta analizar el APK final y obtener una nueva revisión de Google Play Protect.

Se encontró una causa plausible de alerta en `LegacyCgiActivity`: un WebView con JavaScript y almacenamiento DOM activados inspeccionaba páginas de routers, recorría frames, buscaba campos y funciones por heurísticas, y ejecutaba `AddEntry()` / `DelEntry()` en el firmware. El flujo usaba endpoints CGI y permitía HTTP explícito. No verificaba el estado final. Se retiró esa automatización y la política global de tráfico sin cifrar. La pantalla restante solo permite navegación HTTPS al mismo host IPv4 privado indicado por el usuario, con JavaScript, almacenamiento DOM, acceso a archivos y acceso a contenido desactivados. La validación TLS estándar de WebView no se anula.

Esto reduce código de alto riesgo, pero no confirma que fuera la causa de la detección. El APK debe volver a escanearse y, si la alerta continúa, remitirse a Google para revisión.

## Superficie revisada

- **Manifest y permisos:** `INTERNET`, estado de red, estado Wi‑Fi y bloqueo multicast. No hay permisos de ubicación, contactos, SMS, accesibilidad, instalación de paquetes ni administración del dispositivo. `allowBackup=false`; componentes internos no exportados salvo el punto de entrada.
- **WebView / credenciales:** no existe puente JavaScript nativo. La pantalla heredada ya no automatiza inicio de sesión o acciones. La tienda de credenciales usa AES/GCM con clave Android Keystore y no está conectada a la interfaz ni a adaptadores. El historial es local y acotado.
- **Red:** las conexiones son descubrimiento local acotado (sondas de alcance, mDNS y SSDP); no hay endpoints externos de analítica, publicidad o telemetría en el código inspeccionado. El escáner no trata una falta de respuesta como desconexión.
- **Dependencias Gradle:** AndroidX Core, AppCompat, RecyclerView, Material y JUnit. No se encontró dependencia dinámica ni repositorio no estándar. El proyecto no tiene Gradle Wrapper, lockfiles ni verificación de hashes de dependencias; la resolución actual depende de las versiones fijadas en los archivos Gradle y los repositorios Google/Maven Central.
- **Recursos:** layouts y valores XML locales; no se encontró código descargado, carga dinámica, assets ejecutables ni configuración de accesibilidad sospechosa.
- **Bloqueo:** el contrato de adaptador y `BlockingManager` exigen sesión autenticada, confirmación, capacidad declarada y estado resultante coincidente. No existe adaptador instalado ni modelo/firmware probado; la pantalla universal no ofrece bloqueo.

## Funcionalidad y límites comprobados en código

La app detecta puerta de enlace, IP local y prefijo; explora como máximo 512 hosts IPv4 y añade vecinos ARP que Android permita leer, además de respuestas SSDP/mDNS seleccionadas. Los nombres solo aparecen si un protocolo local los anuncia. Android moderno puede impedir leer `/proc/net/arp`; una MAC o fabricante no están garantizados. El código no contiene una base OUI ni una fuente verificada de fabricantes, y no infiere el fabricante desde la IP de puerta de enlace.

No se añade compatibilidad de router especulativa. Hace falta el modelo exacto, versión de firmware y evidencia de sesión, listado y lectura posterior del estado para implementar cada adaptador. Muchas interfaces de administración ofrecen HTTP únicamente; la pantalla heredada ahora no las abre porque se prioriza no enviar credenciales sin cifrar.

## Procedimiento de revisión del APK

1. Ejecutar el workflow `Compilar APK` desde `main` o manualmente. Este workflow ya corre `testDebugUnitTest`, crea `assembleDebug` y publica el artefacto temporal `RouterMac-debug` en la ejecución de GitHub Actions.
2. Descargar el APK exacto del artefacto y registrar su SHA-256 (`sha256sum app-debug.apk`) y el identificador de la ejecución/commit.
3. Instalar y escanear ese mismo APK en un dispositivo actualizado. Guardar captura de la alerta, fecha/hora, versión de Android, versión de Play Protect, nombre de detección y SHA-256 del APK.
4. Si se mantiene la detección, enviar el APK y esos datos mediante el canal oficial de revisión de aplicaciones de Google Play Protect. No cambiar el APK para ocultar indicadores ni distribuir una versión como segura antes de la revisión.

El artefacto de Actions es efímero y no equivale a una publicación permanente. No se publicó una versión nueva desde este entorno.

## Verificación de esta revisión

Se intentó ejecutar `gradle testDebugUnitTest assembleDebug --stacktrace`, pero el comando no pudo iniciarse: `gradle: not found`. Tampoco existe `gradlew` en el repositorio. Por tanto, no se dispone de resultados de pruebas, APK nuevo ni análisis del APK compilado en este entorno. El workflow existente podrá producirlos en GitHub cuando se ejecute.
