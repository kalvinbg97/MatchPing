<p align="center">
  <img src="docs/img/logo.png" alt="MatchPing" width="520">
</p>

<p align="center">
  <a href="README.md">Español</a> · <b>English</b>
</p>

<p align="center">
  <b>Accept your Dota 2 matches from your phone.</b><br>
  Go to the kitchen, the bathroom or the couch while you queue: MatchPing alerts your phone and you answer from there.
</p>

<p align="center">
  <a href="../../releases/latest"><b>⬇️ Download</b></a> ·
  <a href="#-installation">Installation</a> ·
  <a href="../../issues/new/choose">💡 Suggest an idea</a> ·
  <a href="#-support-the-project">💛 Donate</a>
</p>

> **Language note:** the Windows program and the Android app are currently in **Spanish** only. They are easy to follow (big buttons, few screens), and this page translates the labels you will see. An English version of the apps is welcome as a [suggestion](../../issues/new/choose): vote for it if it already exists.

---

## What it does

MatchPing is two pieces that talk to each other over your home Wi-Fi: a program for **Windows** and an app for **Android**.

- 🔔 **Phone alert** when Dota finds a match, with sound and full screen, even with the phone locked.
- ✅ **Accept the match from your phone** with one tap.
- 🛡️ **Ready check**: answer *Ready* or *Not ready*, send the ready check to your party and see who is ready, with the 30-second countdown.
- 🔍 **Find and cancel a match** from your phone (with the last mode you picked in Dota).
- ⏱️ **Search time**: how long you have been queuing, also in the phone notification.
- 🏠 **Local network only**: no internet, accounts or servers. It does not collect your data.
- 🆓 **Free**, no ads.

<p align="center">
  <img src="docs/img/pc.png" alt="MatchPing program for Windows" width="760">
</p>
<p align="center">
  <img src="docs/img/movil-conexion.png" alt="Connect to the PC" width="250">
  <img src="docs/img/movil-controles.png" alt="Controls" width="250">
  <img src="docs/img/movil-aviso.png" alt="Phone alert" width="250">
</p>

### How it works

The PC program **looks at the image on your screen** for the Dota buttons you register (Accept, Ready, Find match…). When one appears, it alerts your phone. **Only when you tap a button on your phone** does the PC click that Dota button. It never acts on its own.

It does not read or modify the game's memory, files or network traffic, and it does nothing during the match.

## ⚠️ Before you use it

MatchPing is **unofficial** and is not affiliated with Valve or Dota 2.

The [Steam Subscriber Agreement](https://store.steampowered.com/agreement) does not allow macros or programs not controlled by humans (§4). MatchPing only performs the clicks you order and gives no in-game advantage, but **we cannot guarantee** that Valve will not consider it an unauthorized tool.

We asked Steam Support (November 2026). Their answer: they do not analyze third-party software, using it is **at each user's discretion**, and VAC only bans cheats that give an advantage over other players. That is **not an approval** from Valve.

**Use it at your own risk.** Details in the [Terms and conditions](docs/legal.en.md).

## ⬇️ Download

Go to [**Downloads (latest version)**](../../releases/latest) and get both files:

| File | For |
|---|---|
| `MatchPing-Setup-x.y.z.exe` | Windows 10 or 11 (64-bit) |
| `MatchPing-vX.YY.apk` | Android 8.0 or later |

**You need:** the PC and the phone on **the same Wi-Fi network**, and Dota 2 in **"Borderless Window"** mode.

## 🔧 Installation

### 1. On the PC

1. Open `MatchPing-Setup-x.y.z.exe`.
2. If Windows shows **"Windows protected your PC"**, click **More info → Run anyway**. It appears because the installer has no paid code-signing certificate, not because something is wrong with it (the code is here for anyone to see).
3. Accept the terms (*Acepto los términos y condiciones*) and finish the installation. MatchPing opens and shows an **address** (*Dirección*) and a 6-digit **code** (*Código*).

### 2. On the phone

1. Open the `.apk` file on your phone. Android will ask you to allow **installing unknown apps** for your browser or file manager: allow it just for this installation.
2. If **Play Protect** warns that the app is unknown, tap **Install anyway**.
3. Open MatchPing, accept the terms (*Aceptar y continuar*) and type the **address** and **code** shown on the PC.
4. Grant the permissions it asks for: **notifications**, **full-screen alerts** and **no battery restrictions**. Without them, alerts may not arrive while the phone is locked (especially on Xiaomi, Infinix, Tecno, Huawei and Samsung).

### 3. Register the Dota buttons (only once)

In the PC program, click each button on the list (*Aceptar partida* = Accept match, *Listo* = Ready, *No listo* = Not ready, *Jugar a Dota* = Play Dota, *Buscar partida* = Find match, *Cancelar búsqueda* = Cancel search…). You get 5 seconds to bring that button into view in Dota and mark it with the mouse. When you see **"8 de 8 listos"** (8 of 8 ready), you are done.

**"Probar aviso en el móvil"** (Test phone alert) checks that everything gets through.

### Closing and minimizing

- The **X** sends MatchPing to the **system tray** (next to the clock); it keeps working and alerting your phone.
- **Minimize** leaves it on the taskbar.
- To quit completely: right-click the tray icon → *Salir de MatchPing* (Quit MatchPing).
- In *Opciones* (Options) you can make it start with Windows, straight into the tray.

## ❓ FAQ

<details>
<summary><b>Is it a virus? My antivirus flags it.</b></summary>

No. The program is written in Python and packaged with PyInstaller, and some antivirus products mistakenly flag that kind of program when it has no paid signature. All the code is in this repository for anyone to review.
</details>

<details>
<summary><b>Does it work away from home or on mobile data?</b></summary>

No. The phone and the PC must be on the same Wi-Fi network. That is on purpose: no internet server is needed and your data never leaves your home.
</details>

<details>
<summary><b>Alerts don't arrive when my phone is locked.</b></summary>

Check that MatchPing has notification permission and **no battery restrictions** (Settings → Apps → MatchPing → Battery). Some brands also require allowing **auto-start** or turning off power saving for the app. In the app, *Ajustes y diagnóstico* (Settings and diagnostics) shows what is missing.
</details>

<details>
<summary><b>Can I minimize Dota while queuing?</b></summary>

Yes. The search time keeps counting and, when the match pops, Dota comes to the front on its own and MatchPing alerts you.
</details>

<details>
<summary><b>Is there an iPhone or Mac version?</b></summary>

Not for now. If you want one, [suggest it](../../issues/new/choose) or vote with 👍 if the suggestion already exists.
</details>

## 💡 Suggest ideas and report bugs

MatchPing is open to new features. If you can think of something that would make it more useful, or something doesn't work:

- **[💡 Suggest a new feature](../../issues/new?template=propuesta.yml)**
- **[🐞 Report a bug](../../issues/new?template=error.yml)**
- **Vote** with 👍 on [other people's suggestions](../../issues?q=is%3Aissue+is%3Aopen+label%3Aenhancement) you also want: the most voted go first.

You can write in English or Spanish.

## 💛 Support the project

MatchPing is free and will stay free. If it saves you from lost matches and you want to support its development, you can buy me a coffee:

<p align="center">
  <a href="https://paypal.me/kalvinbg97"><img src="https://img.shields.io/badge/Donate%20with-PayPal-0070BA?style=for-the-badge&logo=paypal&logoColor=white" alt="Donate with PayPal"></a>
</p>

Donations are voluntary and do not unlock extra features.

## 👩‍💻 For developers

```
pc/        Windows program (Python + Tkinter, OpenCV) and installer (PyInstaller + Inno Setup)
android/   Android app (Java, no Gradle)
docs/      Legal documents and images
```

**PC from source:** `pip install -r pc/requirements.txt` and `python pc/matchping.py` (Windows). To build the installer: `pc/construir_instalador.bat` (see `pc/COMO-CREAR-EL-INSTALADOR.txt`).

**Android:** `android/build.sh` with SDK build-tools 29 and an API 33 `android.jar` (`AJAR=/path/android.jar`). Without the author's key, the APK is signed with a test key and cannot be installed over the official one.

**Protocol:** the PC opens an HTTP server on port 8765 (local network only), protected by the 6-digit code. The phone listens on `GET /events` (Server-Sent Events) and sends commands with `POST /cmd`.

## 📄 Legal

- [Terms and conditions, privacy policy and legal notice](docs/legal.en.md) ([Spanish original](docs/legal.md))
- Dota, Dota 2, Steam and Valve are trademarks of Valve Corporation. MatchPing uses no images, sounds or assets from Dota 2.
- Cinzel typeface under the [SIL Open Font License](https://openfontlicense.org).
- The code is published so it can be reviewed; see the terms of use in [LICENSE.md](LICENSE.md).
