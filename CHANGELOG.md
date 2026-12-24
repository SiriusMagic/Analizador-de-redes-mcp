# Redes 1.0.3: «Velocidad» con el medidor nuevo

> **No probado en un teléfono real.** Las pantallas se revisaron en el ordenador: tema claro, tema negro y letra grande.

**«Velocidad», con el diseño pedido**
- **Medidor redondo** con anillo de azul verdoso a verde, marcas por dentro, brillo suave y un punto donde acaba. La velocidad va grande en
  el centro. La escala sigue siendo logarítmica, de 0 a 1000 Mbps: media vuelta no es la mitad de la velocidad.
- **Descarga, subida, ping y jitter** en una tarjeta con relieve, con su icono y una línea entre cada uno.
- **«Sirve para»** con pastillas de borde fino: ✓ verde si alcanza y ✗ roja si no.
- **Internet → punto de acceso → teléfono** con tarjetas en relieve y una flecha verde.
- Con letra muy grande, los textos de estos sitios estrechos crecen hasta 1,2 veces para no cortarse.

Solo cambia el aspecto: las mediciones, los permisos y lo que puede pedir la IA son los de la 1.0.2, así que no hay
herramienta MCP ni frase de Arka nuevas («mide mi velocidad» sigue igual).

# Redes 1.0.2: gastar tus datos lo decides tú, no la IA

> **No probado en un teléfono real.** Pasa las pruebas en el ordenador, con datos inventados y ataques simulados.
>
> **Reduce el riesgo, no lo elimina.** Una app con permiso de **accesibilidad** puede leer la pantalla y tocar por ti: contra
> eso esta app no puede hacer nada. Los códigos en los nombres se reconocen por patrones: puede escaparse alguno.

**Fallos corregidos**
- **La IA podía gastar tus datos móviles** con solo decir que ya te había preguntado (`allow_mobile`). Tampoco avisaba en un
  Wi‑Fi de uso medido, como el de otro teléfono. Ahora en los dos casos lo confirmas tú dentro de Redes.
- **Los nombres salían tal cual:** una clave escrita en el nombre de una red, de un dispositivo o de otro teléfono le llegaba a
  la IA y a Inicio. Ahora sale como `••••••`.

**Lo que pide la IA**
- Espera tu «Confirmar» dentro de Redes: medir la velocidad con datos móviles o en una red de uso medido. *Arka: «mide mi
  velocidad».* Ves la red y cuántos MB puede gastar. En un Wi‑Fi normal sigue siendo inmediata, igual que medir la latencia.
- Lo lees entero antes. Si ya estás en otra red o algo cambió desde que se pidió, no se hace nada. Como mucho 3 peticiones esperando y 5 cada diez
  minutos (`TOO_MANY`); caducan en una hora. La notificación no tiene botones ni dice de qué se trata.
- **Ninguna herramienta abre un puerto, busca dispositivos ni los examina.** Eso lo haces solo tú, tocando en Redes. Las reglas
  del puerto de la 1.0.1 no cambian: se abre tras tu toque y solo durante la prueba.

**Órdenes de otras apps**
- Cualquier app puede abrir Redes, pero solo se muestra algo: nada se confirma, se borra ni se enciende desde fuera, y las
  órdenes no se repiten al volver desde las apps recientes.

**Conexión con Arka**
- **Solo tú la enciendes, dentro de Redes** (Ajustes › Conexión IPC con Gateway Hub).
- **Dura 1, 7 o 30 días** (7 de fábrica). **Al actualizar queda apagada** y la app lo explica una vez.
- **Toda petición va firmada**, siempre. Las versiones de Arka que no firman dejan de funcionar.

**Lo que pierdes:** un toque al medir con datos móviles desde Arka, y encender de nuevo la conexión cada cierto tiempo.

# Redes 1.0.1: ningún puerto abierto hasta que tú lo permites

**Instalación:** se actualiza encima de la 1.0.0 sin desinstalar (mismo certificado, SHA‑256 `63c0404f…f986cd`).

- **Velocidad › Entre dispositivos:** entrar en la página ya no abre ningún puerto ni anuncia nada; solo busca otros
  teléfonos (mDNS). El puerto se abre al tocar **«Permitir que otro teléfono mida»** y se cierra solo: al terminar la
  prueba, a los 2 minutos sin prueba, al tocar «Cerrar puerto», al salir de la página o al dejar la app (también si se
  apaga la pantalla). Una prueba en marcha no se corta a los 2 minutos, pero a los 3 el puerto se cierra pase lo que
  pase. Volver a la app no lo abre otra vez.
- **Un solo teléfono:** el primero de tu red (/24) que empieza una prueba de Redes se queda con el puerto; los demás se
  rechazan, y se corta a quien estuviera conectado sin decir nada. Al cerrar se cortan también las conexiones abiertas.
- **La pantalla lo dice:** «Puerto cerrado» o «Puerto abierto», la dirección, cuánto queda, con quién se mide y por qué se cerró.
- La lista quita el teléfono que cierra su puerto y guarda una sola fila por dirección.
- **Con Redes 1.0.0 en el otro teléfono** el protocolo es el mismo: la 1.0.0 puede medir contra la 1.0.1 cuando esta tiene
  el puerto abierto, y al revés basta que la 1.0.0 tenga su página abierta (esa versión sigue abriendo el puerto al entrar).
- **Preguntas UDP** (SSDP, NetBIOS, SNMP y DNS): ya se cerraban siempre; ahora «Detener» corta también la espera de SSDP, y
  las de NetBIOS, SNMP y DNS solo reciben de la dirección a la que preguntan. La del DNS local no es parte de
  «Descubrir»: se hace mientras «Velocidad», «Señal» o «Latencia de red» están a la vista, o en `network_latency_test`, y
  dura 1,5 s como mucho.
- **MCP:** sin herramienta nueva, a propósito: la IA no puede abrir el puerto. `network_lan_speed` sigue siendo de solo
  lectura (motivo en `ROADMAP.md`, «Excluido»).

**No probado en un teléfono real:** el anuncio y la búsqueda mDNS, la prueba entre dos teléfonos (tampoco con uno en 1.0.0)
y el cierre al apagar la pantalla o dejar la app. En el ordenador sí se probó un puerto de verdad en la propia máquina: la
prueba completa, el rechazo de un segundo par y que, al cerrar, la conexión se rechaza.

# Redes 1.0.0: tu red local a fondo

**Instalación:** se actualiza encima de la 0.8.3 sin desinstalar: el APK está firmado con el mismo certificado
(SHA‑256 `63c0404f…f986cd`, comprobado con `apksigner verify --print-certs` en los dos APK). El historial, los lugares y
las exploraciones se conservan.

- **Descubrir › Wi‑Fi, más nombres:** al tocar «Buscar», además del toque a cada dirección de tu /24, Redes escucha
  **mDNS** (impresoras, Chromecast, AirPlay, Home Assistant, escáneres, carpetas compartidas, otros teléfonos con Redes…),
  envía una búsqueda **SSDP** y lee la descripción **UPnP** solo si está en tu red (http, sin redirecciones, 64 KB como
  mucho), pregunta el nombre **NetBIOS** y el nombre del sistema por **SNMP** (solo lectura, comunidad pública, solo
  `sysName`). Todo se junta en una fila por dispositivo con su tipo (router, teléfono, impresora, TV…). Nada sale a internet.
- **Ficha del dispositivo** (toca una fila): dirección, tipo, lo que dijo de sí mismo por cada vía, **Ping** (10 veces,
  promedio y pérdida) y **Puertos comunes** (una lista fija de 23 puertos conocidos, 4 a la vez con pausa, y el mismo
  dispositivo no otra vez antes de 30 s). Solo dispositivos de tu propia /24, solo cuando tocas. Sin fuerza bruta ni contraseñas.
- **Velocidad › Entre dispositivos:** abre la página en dos teléfonos con Redes en la misma red; cada uno escucha en un
  puerto al azar de su dirección (solo mientras la página está a la vista, solo teléfonos de tu /24) y se anuncia por mDNS
  (`_redes-speed._tcp`). Toca el otro (o escribe `IP:puerto`) y mide latencia, descarga y subida por la red local, sin
  internet. Historial de hasta 50 pruebas en el teléfono.
- **Señal › Comparar puntos de acceso:** de entrada, los de tu red en cada banda; elige hasta 4 de la lista. Curvas de
  señal, banda, canal, ancho, distancia aproximada, carga del canal, cuál es el tuyo y cuál conviene («Mejor»).
- **Señal › Latencia › Servidor DNS:** latencia y pérdida de una pregunta DNS pequeña al DNS de tu teléfono, solo si ese
  servidor está en tu red y el DNS privado está apagado (si no, lo dice y no mide). Sin hosts nuevos.
- **Ajustes › Avisos de conexión** (apagados de fábrica): una notificación cuando el Wi‑Fi se conecta, se desconecta o
  cambia de punto de acceso (con los canales). Funcionan mientras Redes sigue abierta o en segundo plano; si Android
  cierra la app, se detienen. Nuevo permiso **POST_NOTIFICATIONS**, que se pide solo al encenderlos (Android 13+).
- **Velocidad, aviso de datos limitados:** en una red con datos limitados, «Iniciar» primero avisa cuánto puede usar la
  prueba, con «Cancelar», «Probar igual» y «No volver a preguntar».
- **Compartir resultado:** debajo del resultado, como texto (fecha, red, ↓ ↑, latencia y fluctuación) a la app que elijas.
  Sin herramienta MCP nueva: `network_speed_result` ya da lo mismo a Arka.
- **Escanear › Salud del canal › un canal:** toca un canal para ver las redes en él y las de canales vecinos que lo
  pisan con su ancho. Sin herramienta MCP nueva: `network_channel_health` y `network_wifi_nearby` ya dan canales y anchos.
- **Privacidad y licencias** propias de Redes en `assets/familia/`, y archivo `LICENSE` (Apache 2.0) en el repositorio.

**Herramientas MCP nuevas (todas de solo lectura; ninguna busca, escanea ni prueba una dirección que mande la IA):**

| Herramienta | Qué lee | Frase en Arka |
|---|---|---|
| `network_devices` | la última búsqueda que hiciste (id, rol, tipo, nombre, vías, tu ping y puertos), sin direcciones | «¿Qué aparatos hay en mi Wi‑Fi?» |
| `network_device_detail` | un dispositivo por su id: todo lo que dijo, ping y puertos abiertos | «¿Qué es el dispositivo 3 y qué puertos tiene abiertos?» |
| `network_lan_speed` | las pruebas entre teléfonos | «¿Cuánto dio la prueba entre mis teléfonos?» |
| `network_ap_compare` | los puntos de acceso de una red en cada banda, el mejor y un consejo | «¿Me conviene otro punto de acceso de mi red?» |
| `network_dns` | latencia y pérdida del DNS local | «¿Mi DNS responde rápido?» |
| `network_notices` | si los avisos están encendidos y los últimos | «¿Se cortó mi Wi‑Fi hoy?» |

`network_lan_speed` da el nombre del otro teléfono (o «IP escrita» si lo escribiste) y su dirección local aparte, en
`address`, como los hosts de «Latencia de red». Arka ve las direcciones locales del router, del DNS, de los hosts que
escribiste y del otro teléfono; nunca las de los demás dispositivos de una búsqueda.

La IA no puede iniciar la búsqueda, el ping, los puertos ni la prueba entre teléfonos: los inicia la persona en el
teléfono. `network_latency_test` ahora también mide el DNS local (el del teléfono, nunca uno de la IA) y lo devuelve en `dns`.
El toque al router se hace solo si el router está en la /24 del teléfono. La descripción UPnP tiene un tope total de 3 s
y cada conexión de «Entre dispositivos» un tope de 15 s, además del de bytes.

**No probado en un teléfono real** (solo con pruebas en el ordenador, con falsos y sin red): mDNS con NsdManager, la
búsqueda SSDP, NetBIOS y SNMP reales, el ping ICMP, la prueba entre dos teléfonos de verdad, la latencia DNS real y las
notificaciones.

# Redes 0.8.3: sensor de movimiento (beta)

- **Descubrir › Movimiento (beta):** con el teléfono quieto, toca **«Empezar»**. Durante unos 10 s aprende cuánto varía
  sola la señal (RSSI) de tu Wi‑Fi y después la lee dos veces por segundo. Avisa **«Posible movimiento»** o
  **«Movimiento detectado»** cuando varía bastante más de lo normal, o cuando su nivel cambia y se queda así (alguien de
  pie en medio). Muestra el nivel de movimiento, la señal del último minuto y la lista de momentos con movimiento.
  **«Detener»** lo para; también se detiene al cambiar de pestaña o salir de la app.
- Si el acelerómetro nota que se movió el propio teléfono, lo avisa y vuelve a aprender la señal.
- **Límites (beta):** solo usa la intensidad de la señal. No ve personas, no las cuenta y no distingue a una persona de un
  animal (para eso haría falta el CSI del Wi‑Fi, que Android no da a las apps). Puede dar falsos avisos. No pide
  permisos; nada se guarda ni sale del teléfono.
- **MCP:** `network_motion` (solo lectura), que dice si el sensor está en marcha, qué detecta ahora y los últimos
  momentos con movimiento. La IA no puede encenderlo: lo enciende la persona en el teléfono.

# Redes 0.8.2: Descubrir solo cuando tú lo pides

- **Descubrir › Wi‑Fi:** ya no busca solo al abrir la pestaña. Tocas **«Buscar»** para preguntar a tu red y **«Detener»**
  para cancelar; si detienes, se conserva la lista de la última búsqueda terminada.
- **Descubrir › Bluetooth:** ya no escucha solo al abrir la pestaña. **«Buscar»** empieza a escuchar y **«Detener»** lo
  para; también se detiene al cambiar de pestaña, salir de Descubrir o dejar la app.
- Sin herramienta MCP nueva: es un cambio de cómo se inicia una búsqueda en pantalla (Descubrir no tiene herramienta MCP,
  porque por MCP no salen direcciones de dispositivos ni BSSID).

# Redes 0.8.1: estados y errores

- **Sin conexión:** en Velocidad y en Latencia de red aparece arriba una franja «Sin conexión» mientras el teléfono no tiene internet.
- **Pantallas vacías que dicen qué hacer:** Historial y «Todos los resultados» sin pruebas (con «Iniciar prueba de velocidad»), una búsqueda sin coincidencias (con «Borrar búsqueda»), Escanear sin redes (con «Buscar de nuevo») y Roaming sin cambios, con el diseño común de la familia.
- **Descubrir › Wi‑Fi:** mientras busca por primera vez se ve la silueta de la lista en vez de una lista vacía.
- **Agregar nuevo host:** el aviso (nombre no válido, ya está en la lista o lista llena) sale bajo la caja mientras escribes, no solo al tocar «Guardar».
- **Agregar lugar:** si el nombre queda en blanco, lo dice bajo la caja.

# Redes 0.8.0: conexión IPC con Gateway Hub

- **Sin Modo MCP, relay ni tokens:** las herramientas de Redes solo llegan a **Arka (Gateway Hub)** por IPC nativo de
  Android firmado (`FAMILIA.md` §3): solo el paquete oficial de Arka con la misma firma, cada petición firmada con
  HMAC-SHA256 por sesión y sin puertos ni enlace público.
- **Ajustes › «Conexión IPC con Gateway Hub»:** un interruptor (apagado de fábrica), «Ir al Hub» y las últimas llamadas
  (cuándo, qué herramienta, resultado; nunca argumentos ni respuestas). Si Arka deja de llegar a Redes, enciéndelo.
- Se borran del teléfono el token y la clave del relay que guardaba la versión anterior.

# Redes 0.7.1

- **Latencia más rápida, todo en paralelo:** el router, Cloudflare y tus hosts se miden a la vez, y cada respuesta se
  muestra en cuanto llega (el router ya no espera a Cloudflare). Un destino lento no se vuelve a preguntar mientras
  espera, y no frena a los demás en el tic de cada segundo. Los dos puertos de cada toque (53 y 80 en el router; 443 y
  80 en los hosts) también se prueban a la vez.

# Redes 0.7.0

- **Latencia de red, su propia página:** tocar la tarjeta mide al momento y la abre. Cada fila (Portal, Cloudflare y los
  hosts que agregues) con su dirección, una línea de las últimas respuestas y los ms en color; se mide cada segundo
  mientras está abierta. El menú ⋮ trae **Agregar nuevo** (escribe un nombre como `x.com` o una IP; «Guardar» solo cuando
  es válido) y **Editar lista** (⊖ quita un host, ≡ arrastra para ordenar, «Hecho»; Portal y Cloudflare siempre quedan).
  Hasta 8 hosts. A cada uno se le da un toque TCP sin datos (`HostKnock`); solo la persona los agrega, la IA solo los lee
  (`network_latency` ahora incluye `hosts`).
- **La prueba de velocidad en una hoja** («Probando velocidad de Internet…»): el camino Internet ┄ teléfono con ↓ y ↑,
  latencia y fluctuación, la fase («Descargar» en celeste, «Subir» en morado), la velocidad en grande y su gráfico
  escalonado en vivo, y el servidor abajo. ✕ detiene la prueba (sin guardar); si la pidió la IA, solo oculta la hoja.
- **Se quitó la pestaña «Red»:** repetía lo que ya muestran Velocidad, Señal y Descubrir.

# Redes 0.6.0

- **Velocidad, nueva pantalla de inicio** (se abre en ella): perfil (abre Ajustes) y «Redes» con el Wi‑Fi en verde;
  el camino de la conexión (tu proveedor y si Internet responde → punto de acceso → este teléfono con su IP); pestañas
  «Prueba de velocidad» y «Todos los resultados»; el botón azul «Iniciar prueba de velocidad» y «Detección automática
  de servidor» (Cloudflare elige el más cercano). Debajo, en tarjetas: **Factores de velocidad del Wi‑Fi** (veredicto
  con (i), Espectro, Potencial de radio y Salud del canal), **Factores de velocidad celular** (una por SIM) y **Latencia
  de red** (Portal y Cloudflare; la flecha abre Señal). Cada tarjeta dice «1 ⚠» o ✓; tocarla muestra qué hacer.
- **Señal, renovada:** «Agregar lugar» arriba; **Intensidad de señal** con **Wi‑Fi / Celular**. En Wi‑Fi, banda, señal
  y velocidad PHY (↓/↑), y tres pestañas: **Señal** (punto de acceso con «CONECTADA» y el gráfico relleno), **Rendimiento**
  (la última prueba de velocidad en esa red y para qué sirve) y **Latencia** (puerta de enlace e Internet, con pérdida de
  paquetes y jitter). En Celular, el gráfico de cada SIM con su calidad (Excelente, Buena, Regular…, «Regular» justo
  cuando Velocidad avisa) y la latencia a Internet. El roaming queda al final.
- **Nuevo: Plano de planta.** En cada habitación toca «Agregar lugar», ponle nombre y se guarda la señal de ese momento;
  la lista va de mejor a peor señal, con su barra, y avisa dónde conviene acercar el router o poner un repetidor
  (`data/Places.kt`, en el teléfono, fuera de copias, hasta 30 lugares).
- **Plano de planta con exploraciones:** botón azul «Crear nueva exploración» y la lista de las guardadas, cada una con su
  nombre, red, fecha y hora, un mapa de calor con la ruta, y los botones **Eliminar** (rojo, pide confirmar) y
  **Compartir** (azul: una imagen del mapa con la leyenda, a la app que elijas). Los «Lugares medidos» siguen debajo.
- **Exploración a pantalla completa** (oscura): arriba el título, los pasos y metros, y «Hecho»; la cámara en vivo con un
  hexágono del color de la señal, el mapa que se va dibujando, la leyenda de dBm, aviso cuando hay poca luz y abajo el
  punto de acceso con sus dBm al momento. Antes explica para qué es la cámara y deja **seguir sin ella** (solo el mapa).
  Sin ARCore ni servicios de Google: la ruta sale de los pasos (acelerómetro) y la brújula, sin permisos; la cámara
  solo se mira, ningún fotograma se guarda ni sale del teléfono. Hasta 20 exploraciones, fuera de copias.
- **Escanear, renovada:** lupa para buscar por nombre o MAC; chips **Todos / 2,4 / 5 / 6 GHz** con cuántas redes hay;
  tu red arriba con «CONECTADA», canal y dBm; dos pestañas: **Escaneo de SSID** (espectro de la banda y cada red con su
  color, MAC, canal y dBm) y **Salud del canal** (cada canal con sus redes, ocupación y nota Excelente/Buena/Regular/Malo,
  marcando «Tu canal» y el «Recomendado»).
- **Página de cada punto de acceso** (toca una red): señal, canal y seguridad, el espectro con esa red resaltada y la tabla
  completa: SSID, MAC, seguridad, canal y frecuencia, ancho, modo PHY (Wi‑Fi 4/5/6/7 y MIMO), velocidad PHY máxima,
  potencia, utilización del canal, clientes y distancia aproximada (lo que el propio router anuncia, Android 11+).
  **Editar** le pone un nombre tuyo, guardado solo en el teléfono y nunca enviado por MCP.
- **Descubrir:** cada dispositivo con icono, nombre, insignia **Portal** o **Yo** y su IP; «Buscando en la red…» con
  progreso; en Bluetooth, la pantalla **Acceso a dispositivos cercanos** con «Solicitar acceso».
- **MCP:** nueva `network_channel_health` (la salud de cada canal de una banda), solo lectura.
- **Barra inferior nueva** con cinco pestañas: Velocidad, Señal, Escanear (las Wi‑Fi cercanas), Descubrir y Red.
- **Tema claro de fábrica**, con fondo blanco y tarjetas con borde fino (los demás temas siguen en Ajustes).
- **Historial de accesos del Modo MCP:** cada petición que llega por el enlace público, o desde otra app del
  teléfono, queda anotada: cuándo, desde qué dirección, la respuesta (401 token equivocado, 429 demasiadas…) y qué
  herramienta se pidió; nunca el token ni los argumentos. Las últimas 200, solo en el teléfono y fuera de copias.
  Solo Arka (misma firma) lo lee y lo muestra en MCP › Puertos, con aviso si alguien insiste. Esta app no abre
  ningún puerto: solo el hub, con su token, llega a ella por el relay.

# Redes 0.5.0

- **Ajustes de Stone, compartidos por toda la familia** (módulo `familia`, el mismo código en todas las apps): Ajustes
  suma **Personalización** (Temas y personalización, **Pantalla inmersiva**, Idioma), **Sistema** (Modo MCP, que abre Arka) y **Ayuda y
  acerca de Redes** (**Opiniones y sugerencias**, **Sobre Redes**).
- **Temas y personalización** en su propia página, como en Stone: vista previa en vivo, tema, color de acento con la
  paleta y el mezclador **«Mío»** (cualquier color), **tamaño de letra**, icono de la app y «Restablecer personalización».
- **Nueva: Pantalla inmersiva**: oculta las barras del sistema en toda la app (apagada de fábrica). Android las muestra
  un instante al deslizar desde el borde.
- **Nuevo: Idioma** dentro de la app (Español o English); se abre de nuevo en el elegido.
- **Nueva: Opiniones y sugerencias** (de Stone): reportar error (con categoría), sugerir función o enviar opinión, hasta
  4 capturas y, si quieres, versión, Android y pantalla. Nada se envía solo: eliges la app para compartirlo.
- **Nuevo: Agitar para reportar** (encendido de fábrica, se apaga en Opiniones y sugerencias): una sacudida deliberada
  abre «Reportar error» con la captura de lo que estabas viendo ya adjunta (queda en la memoria temporal de la app).
- **Nueva: Sobre Redes**: icono, versión, Calificarnos (GitHub), Política de privacidad, Términos de servicio y Licencias
  de código abierto.

