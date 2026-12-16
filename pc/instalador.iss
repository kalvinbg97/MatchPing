; Instalador de MatchPing (Inno Setup 6)
; Se compila con construir_instalador.bat, que antes crea dist\MatchPing\ con PyInstaller.

#define MyAppName "MatchPing"
#define MyAppVersion "1.2.0"
#define MyAppExe "MatchPing.exe"
#define Img "instalador_img\"

[Setup]
AppId={{8F3C2A51-6B7D-4E2A-9C61-4D5B7A1E9F20}
AppName={#MyAppName}
AppVersion={#MyAppVersion}
AppVerName={#MyAppName} {#MyAppVersion}
AppPublisher=MatchPing
AppComments=Acepta tu partida desde el móvil.
DefaultDirName={autopf}\{#MyAppName}
DefaultGroupName={#MyAppName}
DisableProgramGroupPage=yes
DisableWelcomePage=no
; Términos, privacidad y aviso legal: hay que aceptarlos para instalar
LicenseFile=legal\licencia.rtf
OutputDir=salida
OutputBaseFilename=MatchPing-Setup-{#MyAppVersion}
SetupIconFile=icono.ico
UninstallDisplayIcon={app}\{#MyAppExe}
UninstallDisplayName={#MyAppName}
Compression=lzma2/max
SolidCompression=yes
PrivilegesRequired=admin
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
CloseApplications=yes
RestartApplications=no
UsedUserAreasWarning=no
VersionInfoVersion={#MyAppVersion}
VersionInfoProductName={#MyAppName}
VersionInfoDescription=Instalador de {#MyAppName}
; Imagen de marca: panel lateral (bienvenida y final) y gema pequeña en la cabecera, en 7 tamaños según el escalado de Windows
WizardImageFile={#Img}lateral-100.bmp,{#Img}lateral-125.bmp,{#Img}lateral-150.bmp,{#Img}lateral-175.bmp,{#Img}lateral-200.bmp,{#Img}lateral-225.bmp,{#Img}lateral-250.bmp
WizardSmallImageFile={#Img}pequena-100.bmp,{#Img}pequena-125.bmp,{#Img}pequena-150.bmp,{#Img}pequena-175.bmp,{#Img}pequena-200.bmp,{#Img}pequena-225.bmp,{#Img}pequena-250.bmp
WizardImageStretch=no
; Modo oscuro (tinta y oro) si esta versión de Inno Setup lo admite (6.5 o posterior)
#ifndef SIN_OSCURO
  #if Ver >= EncodeVer(6,5,0)
WizardStyle=modern dark
  #else
WizardStyle=modern
  #endif
#else
WizardStyle=modern
#endif

[Languages]
Name: "spanish"; MessagesFile: "compiler:Languages\Spanish.isl"

[Messages]
spanish.WelcomeLabel1=Bienvenido a MatchPing
spanish.WelcomeLabel2=Este asistente instalará [name/ver] en tu PC.%n%nCon MatchPing tu móvil te avisa cuando Dota encuentra partida o te piden la señal de preparados, y puedes responder desde ahí aunque estés lejos del ordenador.%n%nEl móvil y el PC deben estar en la misma red wifi.
spanish.WizardLicense=Términos y condiciones
spanish.LicenseLabel=Lee esto antes de continuar.
spanish.LicenseLabel3=Estos son los Términos y condiciones, la Política de privacidad y el Aviso legal de MatchPing. Debes aceptarlos para instalarlo.
spanish.LicenseAccepted=&Acepto los términos y condiciones
spanish.LicenseNotAccepted=&No acepto
spanish.FinishedHeadingLabel=MatchPing está listo
spanish.FinishedLabel=Para empezar:%n%n1. Abre MatchPing en el PC.%n2. Instala la app MatchPing en tu móvil.%n3. En el móvil escribe la dirección y el código que muestra la ventana.%n4. Registra los botones de Dota con el asistente (haz clic en cada uno).
spanish.FinishedLabelNoIcons=Para empezar:%n%n1. Abre MatchPing en el PC.%n2. Instala la app MatchPing en tu móvil.%n3. En el móvil escribe la dirección y el código que muestra la ventana.%n4. Registra los botones de Dota con el asistente (haz clic en cada uno).

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"
Name: "autostart"; Description: "Abrir MatchPing al iniciar Windows (en la bandeja)"; GroupDescription: "Opciones:"; Flags: unchecked

[Files]
Source: "dist\MatchPing\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{autoprograms}\{#MyAppName}"; Filename: "{app}\{#MyAppExe}"
Name: "{autodesktop}\{#MyAppName}"; Filename: "{app}\{#MyAppExe}"; Tasks: desktopicon

[Registry]
; Inicio con Windows, directo a la bandeja (la misma entrada que cambia la ventana Opciones del programa)
Root: HKCU; Subkey: "Software\Microsoft\Windows\CurrentVersion\Run"; ValueType: string; ValueName: "MatchPing"; ValueData: """{app}\{#MyAppExe}"" --minimizado"; Tasks: autostart; Flags: uninsdeletevalue
; Al desinstalar se quita también si se activó desde Opciones
Root: HKCU; Subkey: "Software\Microsoft\Windows\CurrentVersion\Run"; ValueName: "MatchPing"; Flags: dontcreatekey uninsdeletevalue

[Run]
; Permite que el móvil se conecte al programa por la red local (puerto 8765), sin la pregunta del firewall
Filename: "{sys}\netsh.exe"; Parameters: "advfirewall firewall delete rule name=""MatchPing"""; Flags: runhidden waituntilterminated
Filename: "{sys}\netsh.exe"; Parameters: "advfirewall firewall add rule name=""MatchPing"" dir=in action=allow program=""{app}\{#MyAppExe}"" enable=yes profile=any"; Flags: runhidden waituntilterminated; StatusMsg: "Permitiendo la conexión del móvil en tu red..."
Filename: "{app}\{#MyAppExe}"; Description: "Abrir MatchPing ahora"; Flags: nowait postinstall skipifsilent

[UninstallRun]
Filename: "{sys}\netsh.exe"; Parameters: "advfirewall firewall delete rule name=""MatchPing"""; Flags: runhidden; RunOnceId: "QuitarReglaFirewall"

; Los datos del usuario (%LOCALAPPDATA%\MatchPing: config.json y botones registrados) no se borran
; al desinstalar, para que una reinstalación o actualización los conserve.
