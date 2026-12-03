# Arquitectura de Redes

Carpeta = package (`android/app/src/main/java/com/zirakusa/redes/`):

| Carpeta | Qué hay |
|---|---|
| `data/` | Lógica pura, con pruebas. `Radio` (`Band`, canal y banda desde la frecuencia, calidad y barras; `SignalLevel`, `Security`, `AccessPoint`, `Channels`: ocupación por canal con solapamiento en 2,4 GHz y `ChannelAdvice`); `Speed` (`Link`, `Use`, `Result`, `SpeedMath`: Mbps, mediana, jitter, rendimiento sin el arranque; `Grade`; `History`); `SpeedTest` (`Transport`, `Phase`, la prueba con varias descargas y subidas a la vez y límite de datos; `Runner`: una prueba a la vez y al historial; `Busy`); `Status` (`WifiNow`, `Status`, `Settings` con el ahorro de datos, `KeyValues`); `Spectrum` (gráfico de espectro: ancho y centro de cada red, `Bell`, ejes `Axis` por banda, escala dBm); `Factors` (`WifiFactors` con espectro, radio y canal; `Verdict` Bueno/Justo/Malo; `CellTech` (con `CellTech.of`: tipo de red de Android → 2G…5G) y `Sim` para los factores celulares); `Signal` (`Ring`, `SignalLog`, `Chart`/`ChartRange`/`ChartPoint` para los gráficos, `Roaming` y `RoamEvent`: cambios de punto de acceso de tu red, en las preferencias); `Latency` (`Pinger`, `Ping`, `LatencyStats`: promedio, jitter y pérdida; `LatencyLog`, `LatencyMeter`: una ronda a la vez, sin Internet durante una prueba de velocidad; `Lan`: direcciones locales y la /24); `Discover` (`Reach`, `Devices`: Portal/Yo/Genérico, orden y búsqueda en la /24; `BleList`); `Origin` (lo que Cloudflare dice de ti, solo en memoria) y `HistoryView` (búsqueda y barras del historial). |
| `ui/` | `RedesState` (único dueño del estado: conexión, redes cercanas, prueba en curso y resultados, ajustes) y `RedesApp` (barra inferior Velocidad · Señal · Escanear · Descubrir · Red; páginas Ajustes, Descubrir e Historial; `AppActions`). |
| `ui/screens/` | `NetworkScreen` (la conexión, `Meter`, direcciones), `SpeedScreen` (inicio: camino de la conexión, pestañas «Prueba de velocidad» / «Todos los resultados», medidor en arco logarítmico, resultado, para qué sirve) con sus piezas en `SpeedParts` (`Look`, `FactorCard`, `LatencyItem`, `PathDiagram`, `StartButton`, `ServerPicker`; los factores del Wi‑Fi y celulares viven aquí); `SignalScreen` (señal, `LineChart` en `Canvas`, latencia, roaming), `HistoryScreen` (`TestCard`, búsqueda), `DiscoverScreen` (Wi‑Fi y Bluetooth), `NearbyScreen` (consejo, bandas, espectro en `Canvas`, tu red, lista con `Bars`), `SettingsScreen`, `Parts`, `Chrome` y `SettingsParts`. |
| `ui/theme/` | `Theme`: `ThemeMode` y `Accent` (verde de fábrica). |
| `mcp/` | Modo MCP, controlado por Arka (`HubLink`: `link`, `connect`, `disconnect`, `status`, `tool`): `Tokens` (`red_…`), `NetTools` (`network_status`, `network_wifi_nearby`, `network_speed_history`, `network_speed_result`, `network_signal`, `network_latency`; con escritura `network_speed_test` y `network_latency_test`; sin BSSID ni direcciones Bluetooth; a través de `NetData`), `McpHandler`, `RelayLink`, `McpMode` (`LiveData`) y `HubLink` (módulo `network_`). |
| `Phone.kt` | Lo que dice Android: `ConnectivityManager`, `WifiManager` (conexión y búsqueda de redes), `TelephonyManager` (4G/5G), ancho y centro de canal de cada red, máximo del enlace y las SIM activas (`SubscriptionManager`: operador, 4G/4G+/5G, señal). |
| `Cloudflare.kt` | `Transport` real: ping, `__down` y `__up` de speed.cloudflare.com con OkHttp, por trozos de 64 KiB y cancelable; de las cabeceras solo lee lugar, IP pública y red del proveedor (`Origin`); `latency()` para «Latencia». |
| `Tests.kt` | El único `Runner` de la app (pantalla y MCP) y `Live`: la señal y la latencia en memoria y el único `Roaming`, compartidos con MCP. |
| `Local.kt` | `Pinger` y `Reach` reales: toque TCP corto (y `isReachable`) solo a direcciones privadas construidas desde sus cuatro números; Internet = `Cloudflare.latency()`. Nombres solo si todos los DNS son locales y no hay DNS privado. |
| `Ble.kt` | Escucha anuncios Bluetooth LE mientras «Descubrir › Bluetooth» está abierta (`BLUETOOTH_SCAN` con `neverForLocation`; ubicación antes de Android 12). |
| `Summary.kt` | `SummaryLines` (pura) y `SummaryProvider`: «Tu conexión» para Inicio, sin pruebas ni internet. |
| `MainActivity.kt` | Crea el estado, lee la conexión cada 2 s mientras está abierta (y la latencia solo con Señal a la vista), escucha nuevas búsquedas, pide permisos e «Ir al Hub». |

## Ajustes compartidos (módulo `familia/`)
`android/familia` trae los Ajustes que toda la familia copia de Stone: Temas y personalización (`LookPage`: vista previa,
tema, acento con «Mío», tamaño de letra, icono), Pantalla inmersiva, Idioma, Modo MCP, Opiniones y sugerencias (con
«Agitar para reportar» y captura) y «Sobre Redes». El tema de la app lo envuelve con `FamiliaHost` y le pasa sus colores;
Ajustes pinta `FamiliaSettingsRows` y abre `FamiliaPageScreen`. **No se edita aquí**: el original vive en Inicio
(`laucher-mcp/android/familia`) y se copia con `python3 tools/sync_familia.py`. Sus pruebas corren con
`:app:testDebugUnitTest`.
