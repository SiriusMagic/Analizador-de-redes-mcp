# Hoja de ruta

## Primero
- **Probar 1.0.2 en un teléfono real:** confirmar una prueba con datos móviles y la conexión con Arka tras actualizar.

## 0.2.0
- Dispositivos en tu red (quién está conectado a tu Wi‑Fi).
- Gráfico de la señal en el tiempo para encontrar el mejor lugar de la casa.
- Prueba de velocidad programada (cada noche) y aviso si baja mucho.

## Después
- Mapa de calor de Wi‑Fi por habitaciones.
- Comparar con lo contratado al proveedor.

## Después de 1.0.0 (pendiente, no hecho)
- Escaneo de todos los puertos (0–65535) de un dispositivo: hoy solo la lista fija de 23 comunes, a propósito.
- Ampliar el barrido a la máscara real de la red (hoy solo la /24 del teléfono).
- Nombres propios para dispositivos de la red (como «Editar» de los puntos de acceso).
- Ficha Bluetooth con lectura GATT (nombre, fabricante, batería).
- Exportar exploraciones como GPX y ajuste de unidades métrico/imperial.
- Lugares: guardar también la señal y tecnología de cada SIM y el rendimiento medido en ese lugar.
- Renombrar una exploración guardada (hoy se nombra solo al terminarla).
- Fabricante por MAC con una tabla local: solo si algún protocolo de la red local llega a dar la MAC (Android ya no deja leer la tabla ARP).

## Excluido (no se hará)
- Prueba de velocidad o datos de puntos de acceso desde routers o consolas de un fabricante: necesita su servidor o su cuenta.
- Protocolos de descubrimiento propios de fabricantes y reconocimiento de equipos con un modelo propio.
- Acceso remoto por VPN, invitaciones y su mosaico rápido: necesita nube y cuenta.
- Lista de servidores de velocidad propios, datos del proveedor de Internet en línea, informes, analíticas y nube.
- Accesorio medidor externo de un fabricante.
- Cuenta de un fabricante: registro, inicio de sesión, SSO, passkeys, doble factor y CAPTCHA.
- Catálogo de productos y firmware descargados de un fabricante.
- Comentarios, comunidad e informes de problemas en línea.
- Puntos de acceso vecinos medidos AP↔AP: solo los da el router de un fabricante (B), sin alternativa local.
- Reconocer con la cámara equipos de un fabricante (B): necesita su modelo propio.
- Herramientas MCP `network_ping`, `network_port_scan`, `network_lan_peers`, `network_lan_speed_test` y `network_ap_detail` (sugeridas por la especificación): no se ofrecen porque Arka nunca inicia búsquedas, escaneos ni pruebas contra direcciones; la persona los inicia en el teléfono y Arka solo lee los resultados (`network_devices`, `network_device_detail`, `network_lan_speed`, `network_ap_compare`).
- Que la IA abra o cierre el puerto de «Entre dispositivos» (herramienta MCP o intención en Arka): no se ofrece porque abrir un puerto deja que otro teléfono se conecte a este; solo lo decide la persona, con un toque en la pantalla. `network_lan_speed` sigue siendo de solo lectura y no dice si el puerto está abierto.
