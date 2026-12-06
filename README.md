# ¿Quién lo dijo? — Juego Cliente–Servidor con TCP/UDP y protocolo JSON

**Asignatura:** Principios de Sistemas de Software Distribuido — Actividad Autónoma 2
**Autor:** Esteban Nicolás Simbaña Mora
**Video de demostración:** _[pegar aquí el enlace al video]_
**Demostración remota:** servidor en **AWS EC2 (Ubuntu 24.04, Java 17)** y cliente en **Windows 11 (Java 24)** conectándose por internet.

---

## 1. Descripción general

Juego cliente–servidor en Java donde el jugador debe adivinar **qué personaje de película dijo una frase**.

- El **servidor TCP** mantiene 10 personajes (Jurassic Park, Pacific Rim, Los Muppets, Shrek y El planeta de los simios). Cada personaje tiene **exactamente 4 frases (pistas)** y **una imagen asociada**.
- El servidor envía al cliente **una imagen + una frase**. El cliente las muestra en la **interfaz gráfica del código base** (`ClientGui`, `PicturePanel`, `OutputPanel`).
- El jugador usa los comandos **`guess`** (adivinar), **`more`** (otra frase del mismo personaje) y **`next`** (pasar a otro personaje).
- Tiene **1 minuto para adivinar 3 frases**. Si lo logra, el servidor envía la **imagen de felicitaciones**; si se acaba el tiempo, la **imagen de derrota**.
- Al terminar, el servidor **pregunta si quiere seguir jugando**. Si responde que no, **cierra la conexión** con ese cliente y sigue disponible para nuevos clientes.
- Hay **sistema de puntos** (más intentos = menos puntos) y un **marcador persistente** (`data/leaderboard.json`), que se muestra al inicio y al final de cada partida.
- La **versión UDP** (reducida) permite al cliente enviar su nombre y recibir una imagen, fragmentada en varios datagramas.

Toda la comunicación (TCP y UDP) usa **mensajes JSON** con un formato común `{ "type": ..., "payload": {...} }`.

---

## 2. Checklist de requisitos

| # | Requisito | Estado | Dónde |
|---|-----------|:------:|-------|
| 1 | Juego cliente–servidor programado en ambos lados | ✅ | `tcp/` |
| 2 | Comunicación TCP con protocolo propio en JSON | ✅ | `common/net/Protocol.java`, sección 6 |
| 3 | Servidor mantiene un conjunto de personajes | ✅ | `data/characters.json` (10 personajes) |
| 4 | 4 frases (pistas) y una imagen por personaje (validado al arrancar) | ✅ | `CharacterBank`, `MovieCharacter` |
| 5 | El servidor envía imagen + frase y el cliente las muestra en la GUI dada | ✅ | mensaje `question`, `ClientGui.showImage` |
| 6 | Comando `guess` | ✅ | `ClientHandler.onGuess` |
| 7 | Comando `more` (otra frase del mismo personaje, máx. 4) | ✅ | `ClientHandler.onMore` |
| 8 | Comando `next` (pasar a otro personaje) | ✅ | `ClientHandler.onNext` |
| 9 | Temporizador: 1 minuto para 3 frases (controlado por el servidor) | ✅ | `GameSession`, `ScheduledExecutorService` |
| 10 | Victoria → imagen de felicitaciones | ✅ | `img/win.jpg`, mensaje `game_over` |
| 11 | Derrota → imagen de derrota (se envía sola al acabarse el tiempo) | ✅ | `img/lose.jpg`, `ClientHandler.onTimeUp` |
| 12 | Al final pregunta si desea continuar; "no" → cierra conexión | ✅ | `ask_continue` / `continue` / `bye` |
| 13 | El servidor queda disponible para nuevos clientes (y atiende varios a la vez) | ✅ | `GameServer` (un hilo por cliente) |
| 14 | Versión UDP: el cliente envía su nombre y recibe una imagen | ✅ | `udp/` |
| 15 | Carpetas `tcp/` y `udp/` separadas | ✅ | estructura, sección 3 |
| 16 | Ejecución con Gradle y parámetros por defecto `localhost:8080` | ✅ | `gradlew runServer`, `gradlew runClient`... |
| 17 | Tipos de mensaje, campos del payload y mensajes de error definidos | ✅ | sección 6 |
| 18 | Integración con `ClientGui`, `PicturePanel`, `OutputPanel` y `GridMaker` | ✅ | `common/gui/` |
| 19 | Sistema de puntos coherente (más intentos = menos puntos) | ✅ | sección 5 |
| 20 | Marcador visible al inicio y al final | ✅ | `greeting`, `game_over` |
| 21 | **Extra:** marcador persistente en archivo | ✅ | `data/leaderboard.json` (escritura atómica) |
| 22 | README con descripción, checklist, instrucciones, UML y protocolo | ✅ | este archivo |
| 23 | Manejo de errores y robustez | ✅ | sección 8 |
| 24 | Video con ejecución remota (servidor en AWS EC2, cliente en Windows) | ✅ | enlace al inicio, sección 4.5 |

---

## 3. Estructura del proyecto

```
adivina-personaje/
├── build.gradle            # configuración común (Java 17+, UTF-8, host/puerto por defecto)
├── settings.gradle         # módulos: common, tcp, udp
├── gradlew / gradlew.bat   # Gradle Wrapper (no hace falta instalar Gradle)
├── common/                 # código base + utilidades compartidas
│   └── src/main/java/common/
│       ├── gui/            # ClientGui, PicturePanel, OutputPanel, GridMaker (código base)
│       └── net/            # Protocol, NetworkUtils, JsonUtils, ImageUtils
├── tcp/                    # IMPLEMENTACIÓN COMPLETA (TCP)
│   └── src/main/java/tcp/
│       ├── server/         # GameServer, ClientHandler, GameSession, MovieCharacter, CharacterBank, Leaderboard
│       └── client/         # GameClient
├── udp/                    # IMPLEMENTACIÓN REDUCIDA (UDP)
│   └── src/main/java/udp/  # UdpServer, UdpClient
├── img/                    # imágenes del juego
│   ├── characters/         # una imagen por personaje
│   ├── win.jpg             # felicitaciones
│   └── lose.jpg            # derrota
├── data/
│   ├── characters.json     # personajes, 4 frases c/u, alias aceptados
│   └── leaderboard.json    # marcador persistente (se crea solo)
└── docs/uml.png            # diagrama UML
```

---

## 4. Compilar y ejecutar

**Requisitos:** JDK 17 o superior (probado con JDK 21 y 24) e internet la primera vez (el wrapper descarga Gradle 8.14.3 y la librería `org.json`). **No hace falta instalar Gradle.**

> - **Windows (PowerShell):** `.\gradlew.bat <tarea>` · **Linux/macOS:** `./gradlew <tarea>`.
> - `-q --console=plain` es opcional: oculta la barra de progreso de Gradle para que la consola se lea mejor.
> - **Tildes en la consola de Windows:** si ves caracteres raros (`┬íBienvenido`), ejecuta `chcp 65001` en esa terminal antes de arrancar. Solo afecta al registro de consola; en la ventana del juego siempre se ven bien.

### 4.1 Compilar
```powershell
.\gradlew.bat build          # Windows
./gradlew build               # Linux/macOS
```

### 4.2 TCP (juego completo): `localhost:8080` por defecto
```powershell
# Terminal 1: servidor
.\gradlew.bat runServer -q --console=plain --no-daemon

# Terminal 2: cliente gráfico
.\gradlew.bat runClient -q --console=plain
```

### 4.3 UDP (versión reducida): `localhost:8080` por defecto
```powershell
# Terminal 1: servidor UDP
.\gradlew.bat runUdpServer -q --console=plain --no-daemon

# Terminal 2: cliente UDP
.\gradlew.bat runUdpClient -q --console=plain
```
> Los servidores TCP y UDP pueden estar encendidos **a la vez** en el puerto 8080, porque son protocolos distintos.

### 4.4 Con otros parámetros (servidor remoto u otro puerto)
```powershell
# Windows (PowerShell): los parámetros con puntos VAN ENTRE COMILLAS
.\gradlew.bat runClient    -q --console=plain "-Phost=203.0.113.10" "-Pport=9000"
.\gradlew.bat runUdpClient -q --console=plain "-Phost=203.0.113.10" "-Pport=9000"
```
```bash
# Linux/macOS
./gradlew runServer    -Pport=9000
./gradlew runUdpServer -Pport=9000
./gradlew runClient    -Phost=203.0.113.10 -Pport=9000
```
> **Importante en PowerShell:** sin comillas, `-Phost=18.224.70.102` se divide en el punto y Gradle responde `Task '.224.70.102' not found`.

Al arrancar, el servidor TCP muestra las IPs de la máquina para que sea fácil conectar el cliente remoto (en AWS muestra la IP **privada**; ver abajo).

### 4.5 Ejecución remota en AWS EC2 (usada en el video)
**1. Crear la instancia:** EC2 → *Launch instance* → **Ubuntu Server 24.04 LTS**, tipo `t2.micro`/`t3.micro` (capa gratuita). En el *Security Group*, reglas de entrada:

| Tipo | Puerto | Origen | Para qué |
|---|---|---|---|
| SSH | 22 | 0.0.0.0/0 (IPv4) | Terminal *EC2 Instance Connect* del navegador |
| Custom TCP | 8080 | 0.0.0.0/0 | Juego TCP |
| Custom UDP | 8080 | 0.0.0.0/0 | Versión UDP |

> Con SSH limitado a *My IP*, *EC2 Instance Connect* falla ("Error establishing SSH connection"), porque esa terminal se conecta desde servidores de AWS. Si la regla se creó con una IP **IPv6**, hay que borrarla y crear una nueva con origen *Anywhere-IPv4*.

**2. Preparar el servidor** (*Connect → EC2 Instance Connect*):
```bash
sudo apt update && sudo apt install -y openjdk-17-jdk git
# memoria de intercambio: la t2.micro tiene solo 1 GB y Gradle puede quedarse corto
sudo fallocate -l 1G /swapfile && sudo chmod 600 /swapfile && sudo mkswap /swapfile && sudo swapon /swapfile

git clone https://github.com/<usuario>/adivina-personaje.git
cd adivina-personaje
sed -i 's/\r$//' gradlew && chmod +x gradlew   # quita los fin de línea de Windows (CRLF)
```

**3. Arrancar los servidores** (una pestaña de *EC2 Instance Connect* para cada uno):
```bash
./gradlew runServer    -q --console=plain --no-daemon
./gradlew runUdpServer -q --console=plain --no-daemon
```

**4. Conectar desde Windows** usando la **Public IPv4 address** que muestra la consola de EC2 (no la `172.31.x.x` que imprime el servidor, que es la IP privada):
```powershell
Test-NetConnection <IP-publica> -Port 8080      # debe decir TcpTestSucceeded : True
chcp 65001
.\gradlew.bat runClient    -q --console=plain "-Phost=<IP-publica>"
.\gradlew.bat runUdpClient -q --console=plain "-Phost=<IP-publica>"
```
> La IP pública cambia si la instancia se detiene y se vuelve a iniciar. Al terminar, conviene hacer *Instance state → Stop* para no consumir horas de la capa gratuita.

### 4.6 Ejecución remota en una VM (alternativa)
VirtualBox con el adaptador en modo **Bridged**, JDK 17+ instalado y `sudo ufw allow 8080/tcp && sudo ufw allow 8080/udp`. Los pasos 2–4 son los mismos que en AWS, usando la IP de la VM.

### 4.7 Problemas comunes
| Síntoma | Causa / solución |
|---|---|
| `Task '.224.70.102' not found` | PowerShell partió el parámetro: usa `"-Phost=<IP>"` entre comillas |
| Caracteres raros en la consola de Windows | Ejecuta `chcp 65001` antes de arrancar |
| VS Code: *Can't use Java 25 and Gradle 8.14.3* | La extensión de Java usa su propio JDK 25: elige **"Use Java 24 as Gradle JVM"**. Desde la terminal funciona igual |
| `bad interpreter: /bin/sh^M` o `Permission denied` en Linux | `sed -i 's/\r$//' gradlew && chmod +x gradlew` |
| `TcpTestSucceeded : False` | Revisa que el servidor esté corriendo, las reglas del Security Group/firewall y que la red (p. ej. la de una empresa) no bloquee el puerto 8080 |
| No aparece la ventana del cliente | Puede haber quedado detrás de otra ventana: usa Alt+Tab |

---

## 5. Cómo se juega

1. El cliente se conecta y el servidor da la bienvenida → escribe tu **nombre**.
2. Se muestra el **marcador** y el menú: `start` (jugar), `leaderboard` (marcador), `quit` (salir).
3. Con `start` comienza la partida de **60 s** y aparece la **imagen + la primera frase**. El tiempo restante se ve en el título de la ventana.

| Lo que escribe el usuario | Mensaje JSON enviado | Efecto |
|---|---|---|
| `guess Ian Malcolm` (o solo `Ian Malcolm`) | `guess` | Intenta adivinar. Ignora tildes y mayúsculas y acepta alias (`malcolm`, `burro`/`asno`...) |
| `more` (o `pista`) | `more` | Muestra la siguiente frase del **mismo** personaje (máx. 4) |
| `next` (o `siguiente`) | `next` | Pasa a otro personaje (revela quién era, no da puntos) |
| `leaderboard` (o `marcador`) | `leaderboard` | Muestra el marcador |
| `quit` (o `salir`) | `quit` | Se despide y cierra la conexión |
| `si` / `no` al final | `continue` | Jugar otra vez / cerrar la conexión |
| `raw <texto>` | (texto tal cual) | **Modo prueba:** envía texto crudo para demostrar el manejo de errores (p. ej. `raw {hola`) |

### Sistema de puntos
- Puntos por acierto = **100 − 20 × intentos fallidos − 15 × pistas extra** (mínimo 10). **Más intentos o más pistas = menos puntos.**
- **Bonificación por victoria:** +2 puntos por cada segundo que sobró.
- Ejemplo: acertar con la 1.ª frase al primer intento = 100; con la 3.ª frase y 1 fallo = 100 − 20 − 30 = 50.

### Marcador (leaderboard)
- Top 10 ordenado por puntaje, con nombre, puntos, resultado y fecha.
- Se muestra **al inicio** (`greeting`), **al final de cada partida** (`game_over`) y cuando el jugador lo pide.
- **Persistente:** se guarda en `data/leaderboard.json` tras cada partida y se recarga al reiniciar el servidor. La escritura es atómica (archivo temporal + reemplazo) y, si el archivo está corrupto, se respalda como `.bak`.

---

## 6. Protocolo JSON

### 6.1 Formato general (sobre)
Todos los mensajes, en ambos sentidos y en TCP y UDP, tienen la misma forma:
```json
{ "type": "<tipo de mensaje>", "payload": { "...": "campos según el tipo" } }
```
- `type` (string, **obligatorio**): tipo de mensaje (encabezado).
- `payload` (objeto, opcional si va vacío): contenido del mensaje.
- Las imágenes viajan en `payload.image` como **Base64** (JPG).

### 6.2 Transporte (framing) en TCP
TCP es un flujo de bytes sin límites entre mensajes, así que cada mensaje se envía así:
```
[ 4 bytes: longitud N (entero big-endian) ][ N bytes: JSON en UTF-8 ]
```
Tamaño máximo por mensaje: 8 MB. Si se recibe una longitud mayor, el servidor responde `MESSAGE_TOO_LARGE` y cierra, porque el flujo ya no se puede resincronizar.

### 6.3 Mensajes Cliente → Servidor (TCP)

| type | payload | Válido en estado | Descripción |
|---|---|---|---|
| `hello` | `name` (string, 1–20 caracteres) | AWAITING_NAME | Presentarse |
| `start` | — | MENU | Iniciar partida |
| `guess` | `answer` (string, 1–60 caracteres) | PLAYING | Intento de respuesta |
| `more` | — | PLAYING | Pedir otra frase del mismo personaje |
| `next` | — | PLAYING | Pasar a otro personaje |
| `leaderboard` | — | cualquiera | Pedir el marcador |
| `continue` | `answer` (boolean) | AWAITING_CONTINUE | `true` = otra partida, `false` = salir |
| `quit` | — | cualquiera | Salir y cerrar la conexión |

### 6.4 Mensajes Servidor → Cliente (TCP)

| type | Campos del payload | Cuándo |
|---|---|---|
| `welcome` | `message`, `protocolVersion`, `expected` | Al conectarse (pide el nombre) |
| `greeting` | `message`, `leaderboard` (arreglo) | Respuesta a `hello` |
| `menu` | `message`, `options` (arreglo) | Tras el saludo |
| `game_start` | `durationSeconds`, `goal`, `hintsPerCharacter`, `message`, `scoring` | Al empezar una partida |
| `question` | `round`, `quote`, `hintNumber`, `totalHints`, `image` (Base64), `imageFormat`, `pointsAvailable`, `score`, `correctCount`, `goal`, `remainingSeconds` | Nueva frase/personaje |
| `hint` | `quote`, `hintNumber`, `totalHints`, `pointsAvailable`, `remainingSeconds` | Respuesta a `more` |
| `result` | `correct`, `message`, `pointsEarned`, `score`, `correctCount`, `goal`, `remainingSeconds`; si acierta: `answer`; si falla: `wrongAttempts`, `pointsAvailable` | Respuesta a `guess` |
| `skipped` | `message`, `answer`, `remainingSeconds` | Respuesta a `next` (luego llega otra `question`) |
| `game_over` | `result` (`win`/`lose`), `message`, `image` (felicitación/derrota), `score`, `timeBonus`, `correctCount`, `goal`, `attempts`, `elapsedSeconds`, `leaderboard` | Al ganar o al acabarse el tiempo |
| `ask_continue` | `message` | Después de `game_over` |
| `leaderboard` | `entries` (arreglo) | Respuesta a `leaderboard` |
| `bye` | `message` | Antes de cerrar la conexión |
| `error` | `code`, `message`, `expected` (opcional: comandos válidos ahora) | Ante cualquier error |

Cada elemento del marcador: `{ "rank": 1, "name": "Nicolás", "score": 355, "result": "win", "correct": 3, "date": "2026-12-05 16:51" }`

### 6.5 Códigos de error

| code | Significado | ¿Se cierra la conexión? |
|---|---|---|
| `INVALID_JSON` | El mensaje no es un objeto JSON válido | No |
| `MISSING_FIELD` | Falta `type` o un campo obligatorio (`name`, `answer`...) | No |
| `UNKNOWN_TYPE` | El `type` no existe | No |
| `INVALID_STATE` | Comando válido pero no en este momento (p. ej. `guess` sin partida) | No |
| `INVALID_VALUE` | Valor inválido (nombre muy largo, `continue` no booleano, `payload` no es objeto...) | No |
| `NO_MORE_HINTS` | Ya se mostraron las 4 frases del personaje | No |
| `MESSAGE_TOO_LARGE` | Longitud anunciada inválida o mayor a 8 MB | Sí |
| `IDLE_TIMEOUT` | Cliente inactivo más de 5 minutos | Sí |
| `SERVER_ERROR` | Error interno inesperado | Sí |

### 6.6 Máquina de estados del servidor (por cliente)
```mermaid
stateDiagram-v2
    [*] --> AWAITING_NAME : conexión / welcome
    AWAITING_NAME --> MENU : hello / greeting + menu
    MENU --> PLAYING : start / game_start + question
    PLAYING --> PLAYING : guess, more, next
    PLAYING --> AWAITING_CONTINUE : 3 aciertos o 60 s / game_over + ask_continue
    AWAITING_CONTINUE --> PLAYING : continue(true)
    AWAITING_CONTINUE --> CLOSED : continue(false) / bye
    AWAITING_NAME --> CLOSED : quit / bye
    MENU --> CLOSED : quit / bye
    PLAYING --> CLOSED : quit / bye
    CLOSED --> [*]
```

### 6.7 Ejemplo de sesión completa (TCP)
```jsonc
// S -> C  (al conectarse)
{"type":"welcome","payload":{"message":"¡Bienvenido a '¿Quién lo dijo?'! ... escribe tu nombre.","protocolVersion":"1.0","expected":["hello"]}}
// C -> S
{"type":"hello","payload":{"name":"Nicolás"}}
// S -> C
{"type":"greeting","payload":{"message":"¡Hola, Nicolás! Este es el marcador actual:","leaderboard":[{"rank":1,"name":"Ana","score":310,"result":"win","correct":3,"date":"2026-12-05 16:40"}]}}
{"type":"menu","payload":{"message":"¿Qué quieres hacer? start = jugar, leaderboard = ver marcador, quit = salir","options":["start","leaderboard","quit"]}}
// C -> S
{"type":"start","payload":{}}
// S -> C
{"type":"game_start","payload":{"durationSeconds":60,"goal":3,"hintsPerCharacter":4,"message":"Tienes 60 segundos para adivinar 3 frases...","scoring":"Acierto = 100 pts - 20 por intento fallido - 15 por pista extra (mínimo 10)..."}}
{"type":"question","payload":{"round":1,"quote":"¡Hoy cancelamos el apocalipsis!","hintNumber":1,"totalHints":4,"pointsAvailable":100,"score":0,"correctCount":0,"goal":3,"remainingSeconds":60,"imageFormat":"jpg","image":"/9j/4AAQSkZJRgABAQAAAQABAAD..."}}
// C -> S
{"type":"more","payload":{}}
// S -> C
{"type":"hint","payload":{"quote":"Hoy, al borde de nuestra esperanza, al final de nuestro tiempo, elegimos creer no solo en nosotros, sino en los demás.","hintNumber":2,"totalHints":4,"pointsAvailable":85,"remainingSeconds":51}}
// C -> S
{"type":"guess","payload":{"answer":"Raleigh"}}
// S -> C
{"type":"result","payload":{"correct":false,"message":"Incorrecto. Intenta otra vez, pide otra pista (more) o pasa al siguiente (next).","pointsEarned":0,"wrongAttempts":1,"pointsAvailable":65,"score":0,"correctCount":0,"goal":3,"remainingSeconds":47}}
// C -> S
{"type":"guess","payload":{"answer":"pentecost"}}
// S -> C
{"type":"result","payload":{"correct":true,"message":"¡Correcto! Era Stacker Pentecost. +65 puntos.","answer":"Stacker Pentecost","pointsEarned":65,"score":65,"correctCount":1,"goal":3,"remainingSeconds":44}}
{"type":"question","payload":{"round":2,"quote":"¿Moi?", "...":"..."}}
// C -> S
{"type":"next","payload":{}}
// S -> C
{"type":"skipped","payload":{"message":"Saltaste esa frase. Era Miss Piggy. ¡Va otra!","answer":"Miss Piggy","remainingSeconds":40}}
{"type":"question","payload":{"round":3, "...":"..."}}
// ... (más aciertos) ...
// S -> C  (al tercer acierto, o enviado solo por el servidor a los 60 s)
{"type":"game_over","payload":{"result":"win","message":"¡FELICITACIONES! Adivinaste 3 frases en 31 s. Puntaje: 323 (incluye +58 por tiempo).","score":323,"timeBonus":58,"correctCount":3,"goal":3,"attempts":4,"elapsedSeconds":31,"leaderboard":[...],"imageFormat":"jpg","image":"/9j/4AAQ..."}}
{"type":"ask_continue","payload":{"message":"¿Quieres seguir jugando? (si / no)"}}
// C -> S
{"type":"continue","payload":{"answer":false}}
// S -> C  (y el servidor cierra el socket)
{"type":"bye","payload":{"message":"¡Gracias por jugar, Nicolás! Cerrando la conexión."}}
```

### 6.8 Ejemplos de mensajes de error
```jsonc
// C -> S (texto que no es JSON):  {hola
{"type":"error","payload":{"code":"INVALID_JSON","message":"El mensaje no es un objeto JSON válido. Formato esperado: {\"type\": \"...\", \"payload\": {...}}"}}

// C -> S: {"payload":{}}
{"type":"error","payload":{"code":"MISSING_FIELD","message":"Falta el campo \"type\" (texto) en el mensaje."}}

// C -> S: {"type":"bailar"}   (estando en el menú)
{"type":"error","payload":{"code":"UNKNOWN_TYPE","message":"Tipo de mensaje desconocido: \"bailar\".","expected":["start","leaderboard","quit"]}}

// C -> S: {"type":"guess","payload":{"answer":"Shrek"}}   (sin partida en curso)
{"type":"error","payload":{"code":"INVALID_STATE","message":"No hay una partida en curso.","expected":["start","leaderboard","quit"]}}

// C -> S: {"type":"hello","payload":{"name":"xxxxxxxxxxxxxxxxxxxxxxxxxxxxxx"}}
{"type":"error","payload":{"code":"INVALID_VALUE","message":"Nombre inválido. Usa de 1 a 20 caracteres (letras, números, espacio, punto, guion)."}}

// C -> S: {"type":"more"}   (ya se vieron las 4 frases)
{"type":"error","payload":{"code":"NO_MORE_HINTS","message":"Ya viste las 4 frases de este personaje. Adivina (guess) o pasa al siguiente (next)."}}

// C -> S: {"type":"continue","payload":{"answer":"quizas"}}
{"type":"error","payload":{"code":"INVALID_VALUE","message":"El campo \"answer\" debe ser true o false."}}
```

### 6.9 Protocolo UDP (versión reducida)
Cada datagrama lleva **un** mensaje JSON en UTF-8, sin prefijo de longitud (el datagrama ya delimita el mensaje).

| Dirección | type | payload |
|---|---|---|
| C → S | `hello` | `name` (1–20 caracteres), `requestId` (identificador de la petición) |
| S → C | `image_chunk` | `requestId`, `seq` (0..total-1), `total`, `totalBytes`, `imageName`, `message`, `data` (fragmento en Base64) |
| S → C | `error` | `code`, `message` (`INVALID_JSON`, `MISSING_FIELD`, `UNKNOWN_TYPE`, `INVALID_VALUE`) |

- Un datagrama UDP admite como máximo unos 65 507 bytes, por eso la imagen se **divide en fragmentos de 32 KB** (unos 44 KB en Base64 cada uno).
- El cliente **reordena** los fragmentos por `seq`, **descarta** los de peticiones viejas (`requestId`) y, si en 3 s no llegan todos, **reintenta** (hasta 3 veces).
- La imagen se elige según el nombre ("tu personaje de la suerte"): el mismo nombre siempre recibe la misma imagen.

```jsonc
// C -> S
{"type":"hello","payload":{"name":"Nicolás","requestId":"f6376bd5"}}
// S -> C (3 datagramas)
{"type":"image_chunk","payload":{"requestId":"f6376bd5","seq":0,"total":3,"totalBytes":72656,"imageName":"kermit.jpg","message":"¡Hola, Nicolás! Tu personaje de la suerte es Kermit.","data":"/9j/4AAQSkZJRg..."}}
{"type":"image_chunk","payload":{"requestId":"f6376bd5","seq":1,"total":3, "...":"..."}}
{"type":"image_chunk","payload":{"requestId":"f6376bd5","seq":2,"total":3, "...":"..."}}
// Error:
{"type":"error","payload":{"code":"UNKNOWN_TYPE","message":"Tipo desconocido: \"bailar\". En UDP solo existe \"hello\" con {name}."}}
```

---

## 7. Diagramas UML

### 7.1 Diagrama de clases principal
![Diagrama UML de clases](docs/uml.png)

<details>
<summary>Versión Mermaid (se ve como diagrama en GitHub)</summary>

```mermaid
classDiagram
    direction LR
    class ClientGui {
      -JDialog frame
      +show(modal)
      +showImage(bytes)
      +appendOutput(msg)
      +setSubmitListener(listener)
      +submitClicked()
    }
    class EventHandlers {
      <<interface>>
      +submitClicked()
      +inputUpdated(text)
    }
    class PicturePanel { +newGame(dim) +insertImage() +showImage(bytes) }
    class OutputPanel { +getInputText() +appendOutput(msg) +addEventHandlers(h) }
    class Protocol { +message(type, payload) +error(code, msg) }
    class NetworkUtils { +send(out, bytes) +receive(in) }
    class GameServer { +main(args) +log(msg) }
    class ClientHandler {
      -State state
      -String playerName
      +run()
      -dispatch(type, payload)
      -onTimeUp(game)
      -endGame(won)
    }
    class GameSession {
      +DURATION_SECONDS = 60
      +GOAL = 3
      +guess(answer) GuessOutcome
      +moreHint() boolean
      +skip() String
      +pointsForCurrent() int
    }
    class MovieCharacter { -List~String~ quotes(4) +matches(answer) }
    class CharacterBank { +load(path) +all() }
    class Leaderboard { +record(name, score, won, correct) +topAsJson() }
    class GameClient { -Phase phase +main(args) -readLoop() -onUserInput(text) }
    class UdpServer { +main(args) -handle(socket, packet) }
    class UdpClient { +main(args) -request(name) -receiveImage() }

    ClientGui ..|> EventHandlers
    ClientGui *-- PicturePanel
    ClientGui *-- OutputPanel
    GameServer --> ClientHandler : crea 1 por cliente
    GameServer --> CharacterBank
    GameServer --> Leaderboard
    ClientHandler --> GameSession
    ClientHandler --> Leaderboard
    CharacterBank *-- "1..*" MovieCharacter
    GameSession --> MovieCharacter
    GameClient --> ClientGui
    UdpClient --> ClientGui
    GameClient ..> GameServer : TCP + JSON
    UdpClient ..> UdpServer : UDP + JSON
    ClientHandler ..> Protocol
    ClientHandler ..> NetworkUtils
    GameClient ..> NetworkUtils
```
</details>

### 7.2 Diagrama de secuencia de una partida (TCP)
```mermaid
sequenceDiagram
    participant U as Usuario
    participant C as GameClient (GUI)
    participant S as ClientHandler
    participant T as Temporizador
    C->>S: conexión TCP
    S-->>C: welcome
    U->>C: escribe su nombre
    C->>S: hello {name}
    S-->>C: greeting {leaderboard} + menu
    C->>S: start
    S->>T: programar fin a los 60 s
    S-->>C: game_start + question {image, quote}
    loop hasta 3 aciertos o fin del tiempo
        C->>S: guess / more / next
        S-->>C: result / hint / skipped (+ question)
    end
    alt 3 aciertos
        S-->>C: game_over {win, imagen felicitación, leaderboard}
    else se acabó el tiempo
        T->>S: onTimeUp()
        S-->>C: game_over {lose, imagen derrota, leaderboard}
    end
    S-->>C: ask_continue
    C->>S: continue {answer:false}
    S-->>C: bye
    S->>S: cierra el socket y sigue aceptando clientes
```

---

## 8. Robustez y manejo de errores

**Servidor TCP**
- Cada cliente se atiende en su propio hilo: un cliente con errores o que se cae **no afecta** a los demás, y el servidor sigue aceptando conexiones.
- JSON mal formado, campos faltantes, tipos desconocidos, comandos fuera de turno y valores inválidos responden con un `error` descriptivo (incluye `expected` con los comandos válidos) y **la sesión continúa**.
- Lectura con `readFully()` y límite de 8 MB por mensaje, para no quedarse con datos incompletos ni reservar memoria sin límite.
- Desconexión abrupta del cliente → se detecta (EOF o `IOException`), se cancela el temporizador y se liberan los recursos.
- Inactividad mayor a 5 minutos → `IDLE_TIMEOUT` y cierre ordenado, para no dejar sesiones colgadas.
- El temporizador vive en el servidor, así que el cliente no puede hacer trampa. El acceso concurrente del hilo lector y del temporizador está sincronizado. Si un comando llega justo después de vencer el tiempo, se procesa como derrota.
- Validaciones al arrancar: `characters.json` debe existir, cada personaje debe tener exactamente 4 frases y su imagen debe existir. Si falta `win.jpg`/`lose.jpg`, se avisa y el juego sigue sin imagen.
- Puerto ocupado o inválido → mensaje claro (en el caso del puerto inválido, se usa 8080).
- Marcador: escritura atómica, acceso sincronizado y recuperación ante un archivo corrupto.

**Cliente TCP**
- Servidor apagado o inalcanzable → mensaje claro (incluye un cuadro de diálogo) en lugar de una excepción.
- Si se cae el servidor → avisa y bloquea la entrada. Al cerrar la ventana → envía `quit` antes de salir.
- Mensajes o imágenes inválidos del servidor se informan y se ignoran sin cerrar el cliente.

**UDP**
- Datagramas inválidos nunca detienen al servidor (cada uno se procesa por separado y con `try/catch`).
- El cliente maneja paquetes perdidos, desordenados, duplicados o viejos (timeout + reintentos + `requestId`), y la red se usa en otro hilo para que la ventana no se congele.

---

## 9. Cambios hechos al código base (`Assignment3Starter`)

Las clases `ClientGui`, `PicturePanel`, `OutputPanel` y `GridMaker` están en `common/src/main/java/common/gui/`. Cada cambio está marcado con `[Agregado]` o `[Modificado]` en el código:

- **Paquete:** de `main.java.Assignment3Starter` a `common.gui`, porque el original no compila con una estructura Gradle estándar.
- **`ClientGui` ahora implementa `OutputPanel.EventHandlers`.** El original hacía `(EventHandlers) this` sin implementar la interfaz, lo que lanza `ClassCastException` al crear la ventana.
- `ClientGui`: se añadieron `showImage(byte[])`, `setSubmitListener`, `setTitle`, `setInputEnabled`, `setOnClose` y métodos seguros para llamarse desde el hilo de red (`SwingUtilities.invokeLater`).
- `PicturePanel`: se añadieron `insertImage(BufferedImage,...)` y `showImage(byte[])` (imágenes recibidas por la red, sin archivo) y el escalado de imágenes grandes.
- `OutputPanel`: la tecla Enter envía, el área de salida no es editable y hace scroll automático, y se añadió `setInputEnabled`.
- `GridMaker`: ignoraba los argumentos (usaba valores fijos); ahora usa los recibidos. Uso: `./gradlew :common:runMaker --args="img/win.jpg 2"`.
- `NetworkUtils` y `JsonUtils` (de la *activity1* del código base): ahora usan `readFully`, límite de tamaño y UTF-8 explícito.

---

## 10. Personalización

- **Frases y personajes:** edita `data/characters.json` (sin recompilar). Cada personaje necesita `id`, `name`, `movie`, `image`, `aliases` y **exactamente 4** `quotes`.
- **Imágenes:** reemplaza los archivos de `img/characters/`, `img/win.jpg` e `img/lose.jpg` manteniendo los nombres (JPG o PNG; se recomiendan unos 480×360 px).
- **Reiniciar el marcador:** borra `data/leaderboard.json`.

> Las frases son traducciones o adaptaciones al español de líneas conocidas de cada película, usadas como pistas del juego con fines académicos.