# Redes (analizador de redes MCP): reglas para agentes

- Lee `ARQUITECTURA.md` (y, para los Ajustes compartidos, la sección «Ajustes compartidos de la familia» de `ARQUITECTURA.md` en Arka, `gateway-hub-mcp`) y abre solo los archivos que necesites.
- Pruebas: `cd android && ./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease` (debe pasar todo).
  Nunca desactives ni saltes una prueba. Lint sin avisos nuevos. Las pruebas no usan internet (`FakeServer`).
- Cada versión: sube `versionCode` y `versionName`, copia el APK a `android/Redes-<versión>.apk` (borra el anterior)
  y anótalo en `CHANGELOG.md`.
- Reglas puras (canales, bandas, señal, seguridad, ocupación y consejo de canal, matemáticas de velocidad, para qué sirve,
  la prueba con `Transport`) en `data/`, sin Android y con pruebas. Las pantallas solo pintan y avisan.
- Internet (excepción aceptada por el dueño para esta app): solo `Cloudflare` y solo a `speed.cloudflare.com`, con datos
  de relleno; y en «Latencia de red», un toque TCP sin datos (`HostKnock`) a los hosts que la persona escribe en el
  teléfono. Nunca una dirección que mande la IA (MCP solo lee esos hosts). Una sola prueba a la vez (`Runner`, compartido con MCP).
- Privacidad: los permisos de ubicación y dispositivos cercanos son solo para nombres de redes; nunca se lee la posición.
  Las pruebas viven solo en el teléfono (fuera de copias). Por MCP no salen los BSSID de las redes vecinas.
- Cada herramienta MCP nueva lleva su prueba en `McpTest`: lista de herramientas, llamada correcta, argumentos malos y
  «no encontrado». Las que cambian algo o gastan datos exigen acceso de escritura (`READ_ONLY` si no).
- Prohibido: `eval`, motores de scripts, SQL concatenado.
- Firma: la de depuración del entorno, igual que el resto de la familia.
- Cada función nueva llega con **su herramienta MCP y su intención en Arka** (o el motivo de no tenerla), con su motivo escrito (el mapa `MCP-MAPA.md` y `FAMILIA.md` vivían en Inicio, que ya no existe).
