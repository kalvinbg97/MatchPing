<p align="center">
  <img src="docs/img/logo.png" alt="MatchPing" width="520">
</p>

<p align="center">
  <b>Español</b> · <a href="README.en.md">English</a>
</p>

<p align="center">
  <b>Acepta tus partidas de Dota 2 desde el móvil.</b><br>
  Vete a la cocina, al baño o al sofá mientras buscas partida: MatchPing te avisa en el móvil y respondes desde ahí.
</p>

<p align="center">
  <a href="../../releases/latest"><b>⬇️ Descargar</b></a> ·
  <a href="#-cómo-se-instala">Cómo se instala</a> ·
  <a href="../../issues/new/choose">💡 Proponer una idea</a> ·
  <a href="#-apoya-el-proyecto">💛 Donar</a>
</p>

---

## Qué hace

MatchPing son dos piezas que hablan entre sí por la wifi de tu casa: un programa para **Windows** y una app para **Android**.

- 🔔 **Aviso en el móvil** cuando Dota encuentra partida, con sonido y pantalla completa, aunque el móvil esté bloqueado.
- ✅ **Acepta la partida desde el móvil** con un toque.
- 🛡️ **Señal de preparados**: responde *Listo* o *No listo*, envía la señal a tu grupo y mira quién está listo, con la cuenta de 30 segundos.
- 🔍 **Buscar y cancelar partida** desde el móvil (con el último modo que elegiste en Dota).
- ⏱️ **Tiempo de búsqueda**: cuánto llevas buscando, también en la notificación del móvil.
- 🏠 **Solo en tu red local**: no usa internet, cuentas ni servidores. No recoge tus datos.
- 🆓 **Gratis**, sin anuncios.

<p align="center">
  <img src="docs/img/pc.png" alt="Programa de MatchPing para Windows" width="760">
</p>
<p align="center">
  <img src="docs/img/movil-conexion.png" alt="Conectar con el PC" width="250">
  <img src="docs/img/movil-controles.png" alt="Controles" width="250">
  <img src="docs/img/movil-aviso.png" alt="Aviso en el móvil" width="250">
</p>

### Cómo funciona

El programa del PC **mira la imagen de tu pantalla** buscando los botones de Dota que tú registras (Aceptar, Listo, Buscar partida…). Cuando aparece uno, avisa al móvil. **Solo cuando tú pulsas un botón en el móvil**, el PC hace un clic en ese botón de Dota. Nunca actúa por su cuenta.

No lee ni modifica la memoria del juego, sus archivos ni su tráfico de red, y no hace nada durante la partida.

## ⚠️ Antes de usarlo

MatchPing **no es oficial** y no está afiliado a Valve ni a Dota 2.

El [Acuerdo de suscriptor de Steam](https://store.steampowered.com/agreement) no permite macros ni programas no controlados por humanos (§4). MatchPing solo hace clics que tú ordenas y no da ninguna ventaja dentro de la partida, pero **no podemos garantizar** que Valve no lo considere una herramienta no autorizada.

Consultamos al soporte de Steam (noviembre de 2026). Su respuesta: no analizan programas de terceros, usarlos queda **a criterio de cada usuario**, y VAC solo sanciona los trucos que dan ventaja sobre otros jugadores. Eso **no es una aprobación** de Valve.

**Úsalo bajo tu propia responsabilidad.** Detalles en los [Términos y condiciones](docs/legal.md).

## ⬇️ Descargar

Ve a [**Descargas (última versión)**](../../releases/latest) y baja los dos archivos:

| Archivo | Para |
|---|---|
| `MatchPing-Setup-x.y.z.exe` | Windows 10 u 11 (64 bits) |
| `MatchPing-vX.YY.apk` | Android 8.0 o posterior |

**Necesitas:** el PC y el móvil conectados a **la misma red wifi**, y Dota 2 en modo **«Ventana sin bordes»**.

## 🔧 Cómo se instala

### 1. En el PC

1. Abre `MatchPing-Setup-x.y.z.exe`.
2. Si Windows muestra **«Windows protegió su PC»**, pulsa **Más información → Ejecutar de todas formas**. Aparece porque el instalador no tiene una firma de pago, no porque tenga algo malo (el código está aquí, a la vista).
3. Acepta los términos y termina la instalación. MatchPing se abre y muestra una **dirección** y un **código** de 6 dígitos.

### 2. En el móvil

1. Abre el archivo `.apk` en el móvil. Android te pedirá permitir **instalar apps de origen desconocido** para tu navegador o gestor de archivos: actívalo solo para esta instalación.
2. Si **Play Protect** avisa de que la app no es conocida, pulsa **Instalar de todas formas**.
3. Abre MatchPing, acepta los términos y escribe la **dirección** y el **código** que muestra el PC.
4. Acepta los permisos que pide: **notificaciones**, **pantalla completa** y **sin restricciones de batería**. Sin ellos, los avisos pueden no llegar con el móvil bloqueado (sobre todo en Xiaomi, Infinix, Tecno, Huawei y Samsung).

### 3. Registra los botones de Dota (una sola vez)

En el programa del PC, haz clic en cada botón de la lista (Aceptar partida, Listo, Buscar partida…). Tendrás 5 segundos para dejar ese botón a la vista en Dota y marcarlo con el mouse. Cuando veas **«8 de 8 listos»**, ya está.

Con **«Probar aviso en el móvil»** compruebas que todo llega bien.

### Cerrar y minimizar

- La **X** lleva MatchPing a la **bandeja**, junto al reloj: sigue funcionando y avisando a tu móvil.
- **Minimizar** lo deja en la barra de tareas.
- Para cerrarlo del todo: clic derecho en el icono de la bandeja → **Salir de MatchPing**.
- En **Opciones** puedes hacer que se abra al encender el PC, directamente en la bandeja.

## ❓ Preguntas frecuentes

<details>
<summary><b>¿Es un virus? Mi antivirus lo marca.</b></summary>

No. El programa está hecho en Python y empaquetado con PyInstaller, y algunos antivirus marcan por error ese tipo de programas cuando no tienen firma de pago. Todo el código está en este repositorio para que cualquiera lo revise.
</details>

<details>
<summary><b>¿Funciona fuera de casa o con datos móviles?</b></summary>

No. El móvil y el PC tienen que estar en la misma red wifi. Es a propósito: así no hace falta ningún servidor en internet y tus datos no salen de casa.
</details>

<details>
<summary><b>No me llegan los avisos con el móvil bloqueado.</b></summary>

Revisa que MatchPing tenga permiso de notificaciones y que esté **sin restricciones de batería** (Ajustes → Apps → MatchPing → Batería). En algunas marcas también hay que permitir el **inicio automático** o desactivar el ahorro de energía para la app. En la app, *Ajustes y diagnóstico* te muestra qué falta.
</details>

<details>
<summary><b>¿Puedo minimizar Dota mientras busco?</b></summary>

Sí. El tiempo de búsqueda sigue contando y, cuando sale la partida, Dota se pone en primer plano solo y MatchPing te avisa.
</details>

<details>
<summary><b>¿Hay versión para iPhone o para Mac?</b></summary>

Por ahora no. Si te interesa, [propónlo](../../issues/new/choose) o vota con 👍 si ya existe la propuesta.
</details>

## 💡 Propón ideas y reporta errores

MatchPing está abierto a nuevas funciones. Si se te ocurre algo que lo haría más útil, o algo no funciona:

- **[💡 Proponer una función nueva](../../issues/new?template=propuesta.yml)**
- **[🐞 Reportar un error](../../issues/new?template=error.yml)**
- **Vota** con 👍 las [propuestas de otros](../../issues?q=is%3Aissue+is%3Aopen+label%3Aenhancement) que también quieras: las más votadas van primero.

## 💛 Apoya el proyecto

MatchPing es gratis y lo seguirá siendo. Si te ahorra partidas perdidas y quieres apoyar su desarrollo, puedes invitarme un café:

<p align="center">
  <a href="https://paypal.me/kalvinbg97"><img src="https://img.shields.io/badge/Donar%20con-PayPal-0070BA?style=for-the-badge&logo=paypal&logoColor=white" alt="Donar con PayPal"></a>
</p>

Cualquier aporte es voluntario y no da acceso a funciones extra.

## 👩‍💻 Para desarrolladores

```
pc/        Programa de Windows (Python + Tkinter, OpenCV) e instalador (PyInstaller + Inno Setup)
android/   App de Android (Java, sin Gradle)
docs/      Documentos legales e imágenes
```

**PC desde el código:** `pip install -r pc/requirements.txt` y `python pc/matchping.py` (Windows). Para crear el instalador: `pc/construir_instalador.bat` (ver `pc/COMO-CREAR-EL-INSTALADOR.txt`).

**Android:** `android/build.sh` con las build-tools 29 del SDK y un `android.jar` de API 33 (`AJAR=/ruta/android.jar`). Sin la clave del autor, la APK se firma con una clave de prueba y no podrá instalarse encima de la oficial.

**Protocolo:** el PC abre un servidor HTTP en el puerto 8765 (solo red local), protegido con el código de 6 dígitos. El móvil escucha `GET /events` (Server-Sent Events) y envía órdenes con `POST /cmd`.

## 📄 Legal

- [Términos y condiciones, política de privacidad y aviso legal](docs/legal.md) ([English](docs/legal.en.md))
- Dota, Dota 2, Steam y Valve son marcas de Valve Corporation. MatchPing no usa imágenes, sonidos ni recursos de Dota 2.
- Tipografía Cinzel bajo la [SIL Open Font License](https://openfontlicense.org).
- El código se publica para que pueda revisarse; consulta las condiciones de uso en [LICENSE.md](LICENSE.md).

