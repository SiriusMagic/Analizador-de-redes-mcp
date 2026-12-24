# Redes (analizador de redes MCP)

Analizador de redes para Android en negro con acento verde. Parte de la familia de Stone, Luma, Calculadora, Notas, Filem,
Brújula, Nivel, Reloj, Calendario, Inicio, QR y Clima: tu IA (Claude, ChatGPT…) puede **ver tu conexión y tus pruebas de
velocidad** por MCP.

## Estado (1.0.3)

**Actualizar a 1.0.1:** no hace falta desinstalar; el APK lleva el mismo certificado que la 1.0.0 y se conservan el
historial, los lugares y las exploraciones.

- **Tu red local (1.0.0):** «Descubrir» junta el toque a cada dirección con mDNS, SSDP/UPnP, NetBIOS y el nombre SNMP
  de solo lectura; cada dispositivo tiene su ficha con ping y una revisión de 23 puertos comunes (solo en tu red y al
  tocar). «Velocidad › Entre dispositivos» mide la red local entre dos teléfonos con Redes; el puerto está
  cerrado hasta que tocas «Permitir que otro teléfono mida» y se cierra solo (1.0.1). «Señal › Comparar puntos de
  acceso», latencia y pérdida del DNS local, y avisos de conexión opcionales (apagados de fábrica).

- **Red:** cómo estás conectado ahora (Wi‑Fi, datos móviles 4G/5G, cable o VPN), si hay internet de verdad, la señal del
  Wi‑Fi en dBm con su calidad, banda y canal, velocidad del enlace, Wi‑Fi 4/5/6/7, seguridad (avisa si es antigua o
  abierta), IP local, router, DNS, DNS privado y si la red tiene límite de datos. Se actualiza cada 2 segundos.
  **Factores de velocidad del Wi‑Fi** (Bueno / Justo / Malo: espectro, potencial de radio con el máximo del enlace, salud
  del canal) y **factores de velocidad celular** (cada SIM activa: operador, 4G/4G+/5G y señal).
- **Velocidad:** prueba como las conocidas (latencia y jitter con 10 pings, luego 3 descargas y 3 subidas a la vez durante
  8 s cada una) contra el servidor público de Cloudflare. El medidor sube mientras mide. Resultado con **para qué sirve**
  (navegar, música, video HD y 4K, videollamadas, juegos en línea, subir archivos grandes) y el historial (hasta 200).
  **Ahorro de datos:** con datos móviles usa como mucho 30 MB (si no, 120 MB).
- **Wi‑Fi cercanas:** **espectro** por banda (2,4 · 5 · 6 GHz): cada red dibujada con su ancho real de canal (20–320 MHz)
  y su señal, la tuya resaltada; tu red, la lista de la banda con canal y ancho, señal y seguridad; y **a qué canal cambiar
  tu router** para que haya menos interferencia.
- **Ajustes:** ahorro de datos, borrar pruebas, **Conexión IPC con Gateway Hub**, Temas, privacidad y versión.
- **Herramientas para Arka (IPC firmado):** de solo lectura también `network_devices`, `network_device_detail`,
  `network_lan_speed`, `network_ap_compare`, `network_dns` y `network_notices` (sin direcciones de los dispositivos encontrados; la IA no inicia búsquedas). `network_status`, `network_wifi_nearby`, `network_channel_health`, `network_speed_history`, `network_speed_result` y, con token de
  lectura y escritura, `network_speed_test` (con datos móviles o en una red de uso medido lo confirmas tú dentro de Redes).
  Tokens `red_…`; módulo `network_` para Gateway Hub. Las direcciones físicas (BSSID) de las redes vecinas no salen.
- **Resumen para Inicio:** «Tu conexión» (la red y la señal, y la última prueba de la semana) en la pantalla «Hoy».
- Los permisos de ubicación y de dispositivos cercanos solo sirven para que Android muestre nombres de redes: Redes no
  lee ni guarda dónde estás. Sin anuncios ni estadísticas.

APK: [`android/Redes-1.0.3.apk`](android/Redes-1.0.3.apk) (`com.zirakusa.redes`, firmado como el resto de la familia y
Gateway Hub).

## Compilar y probar

```bash
cd android
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleRelease
```

## Siguiente

Ver [`ROADMAP.md`](ROADMAP.md).

## Licencia

Apache 2.0 ([`LICENSE`](LICENSE)).
