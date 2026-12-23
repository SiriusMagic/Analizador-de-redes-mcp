## Lo que vale en toda la familia
- {app} no crea cuentas, no muestra anuncios y no incluye rastreadores ni analíticas.
- Tus datos y ajustes (pruebas, lugares, exploraciones, nombres de puntos de acceso, hosts y avisos) se quedan en el teléfono, en el almacenamiento privado de la app, y no entran en las copias de seguridad. Se borran al desinstalarla o al borrar sus datos en los ajustes de Android.
- No vendemos ni compartimos información personal.

## Internet
- La prueba de velocidad usa solo el servidor público de Cloudflare (speed.cloudflare.com), con datos de relleno. Cloudflare ve tu dirección IP pública, como cualquier sitio web.
- «Latencia de red» da un toque TCP sin datos a los hosts que tú escribes en el teléfono; el nombre se busca con el DNS de tu teléfono.
- Nada más sale a internet.

## Tu red local
- «Descubrir» pregunta solo a tu propia red cuando tocas «Buscar»: un toque a cada dirección de tu red, mDNS, SSDP (y la descripción UPnP de equipos de tu red), NetBIOS y el nombre del sistema por SNMP de solo lectura. La lista vive en memoria y no se guarda.
- La ficha de un dispositivo hace ping y revisa una lista corta de puertos comunes solo cuando tú lo tocas y solo en tu red. Sin contraseñas ni ataques.
- «Entre dispositivos» no abre ningún puerto al entrar. Solo si tocas «Permitir que otro teléfono mida» abre uno al azar y lo anuncia en tu red; acepta un único teléfono de tu misma red y se cierra al terminar la prueba, a los 2 minutos sin prueba, a los 3 minutos en cualquier caso, o al salir de la página o de la app. La IA no puede abrirlo. Los resultados se guardan en el teléfono.
- La latencia del DNS se mide solo si tu servidor DNS está en tu red y el DNS privado está apagado.

## Permisos
- Ubicación y dispositivos Wi‑Fi cercanos: solo para que Android muestre nombres de redes y puntos de acceso. Redes nunca lee dónde estás.
- Teléfono: operador, tecnología y señal de cada SIM. Bluetooth: escuchar anuncios cercanos mientras buscas. Cámara: ver lo que tienes delante durante una exploración; no se guarda ninguna imagen.
- Notificaciones (Android 13+): solo si enciendes «Avisos de conexión» (apagados de fábrica).

## Arka
- Conexión IPC con Gateway Hub (apagada de fábrica): solo si la enciendes, Arka (firmada con la misma clave) puede leer dentro del teléfono tu conexión, pruebas, señal, latencia y la última búsqueda de dispositivos. Arka ve las direcciones locales de tu router, de tu servidor DNS, de los hosts que escribiste y del otro teléfono de una prueba entre dispositivos; nunca las direcciones de los demás dispositivos encontrados en una búsqueda. Con acceso de escritura puede iniciar una prueba de velocidad o de latencia; nunca puede escanear ni probar una dirección que elija la IA. Sin puertos, sin relevo y sin internet.

## Opiniones y enlaces
- Opiniones y sugerencias: {app} prepara el informe y tú eliges con qué aplicación enviarlo. Con «Agitar para reportar» se guarda una captura de la pantalla en la memoria temporal de la app; solo sale si tú la compartes.
- Enlaces como «Calificarnos» abren tu navegador en un sitio de terceros, con su propia política.

## Menores de edad
{app} no está dirigida a menores de 13 años y no recopilamos a sabiendas datos de menores.

## Tus derechos
La Ley Orgánica de Protección de Datos Personales de Ecuador te reconoce los derechos de acceso, rectificación, eliminación, oposición y portabilidad. Como no recibimos tus datos, puedes ejercerlos tú mismo desde el teléfono. Para cualquier consulta: github.com/{repo} (sección Issues).
