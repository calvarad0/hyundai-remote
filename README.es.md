# Control Hyundai

[English](README.md) · **Español**

Una app de Android para controlar un televisor Hyundai con Android TV o Google TV.

- **Wi-Fi:** encendido, volumen, silencio, flechas, OK, Atrás, Inicio, escribir texto, búsqueda por voz y abrir aplicaciones. No hace falta activar las opciones de desarrollador del TV.
- **Infrarrojo:** en teléfonos con emisor infrarrojo, los mismos botones. Funciona sin red.

La app está en español e inglés, y necesita Android 8.0 o posterior.

> Este es un proyecto personal no oficial. No está afiliado a Hyundai, a Google ni a los dueños de las aplicaciones que abre; sus nombres y logotipos les pertenecen.

## Probado con

Un televisor `SW5_HYUNDAI` y un Redmi Note 14 Pro. Por Wi-Fi usa el protocolo estándar de control remoto de Android TV, así que puede funcionar con otros modelos con Android TV o Google TV. Los códigos infrarrojos son para televisores fabricados por Skyworth.

## Instalar

Descarga el APK de la [última versión](https://github.com/calvarad0/hyundai-remote/releases/latest) en el teléfono y ábrelo. Android pide permiso para instalar aplicaciones de fuera de Play Store. También puedes [compilarla tú](#compilar).

## Cómo se usa

1. Enciende el TV y conecta el teléfono a la misma red.
2. Abre la app y elige el TV. Si no aparece, escribe su dirección IP.
3. Escribe el código de seis caracteres que muestra el TV.

El teléfono recuerda los televisores emparejados, así que volver a uno de ellos no pide código.

### Escribir

Primero selecciona un cuadro de texto en el TV y luego usa **Escribir en el TV**. Lo que envías reemplaza el contenido del cuadro, o se agrega a él si el TV no informa cuál es.

### Voz

Mantén presionado el botón del micrófono mientras hablas y suéltalo al terminar. Con un lector de pantalla, un clic empieza y otro termina.

- La primera vez solo pide permiso para usar el micrófono.
- El micrófono se usa solo mientras presionas el botón, durante 30 segundos como máximo.
- Funciona por Wi-Fi, con televisores que ofrecen búsqueda por voz.

### Aplicaciones

Desliza hacia la página que está a la derecha del control, o toca la pestaña **Aplicaciones**. No está disponible en modo infrarrojo.

Con **Editar** eliges qué aplicaciones mostrar, o agregas las tuyas con un nombre y un enlace, como `plex://` o una dirección web. El TV no le informa al teléfono qué aplicaciones tiene instaladas.

Una aplicación sin enlace propio se puede agregar con `https://play.google.com/store/apps/details?id=<paquete>`. Eso debería abrir su página en Play Store, donde OK abre la aplicación.

## Compilar

Necesitas JDK 21 y el SDK de Android con la plataforma 37.2. Haz que `JAVA_HOME` y `ANDROID_HOME` apunten a ellos y ejecuta:

```sh
./gradlew :protocol:test :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Si prefieres tener las herramientas dentro del proyecto, ponlas en `.toolchain/jdk` y `.toolchain/sdk`, que Git ignora, y ejecuta `. ./env.sh` antes de esos comandos.

## Cómo está organizado

| Módulo | Contenido |
| --- | --- |
| `protocol` | Android TV Remote v2 (emparejamiento en el puerto 6467, control en el 6466) y los códigos infrarrojos. Es Kotlin puro: sus pruebas se ejecutan en la PC contra un TV simulado. |
| `app` | Búsqueda de televisores, almacenamiento y pantallas en Compose. |

- **Conexión:** la app se conecta solo mientras está visible, porque el TV reemplaza su teclado en pantalla mientras hay un teléfono conectado. Si la conexión se corta, se reconecta sola.
- **Seguridad:** el código de emparejamiento comprueba el certificado del TV. A partir de ahí, la app solo acepta ese certificado.

## Licencia

[MIT](LICENSE). La app también incluye [software de terceros](THIRD_PARTY.md).

## Fuentes

- **Protocolo:** [descripción de Libremote](https://github.com/sonalder-darlene/libremote-android-tv/blob/main/PROTOCOL.md) y [androidtvremote2](https://github.com/tronikos/androidtvremote2).
- **Códigos infrarrojos:** [Flipper-IRDB](https://github.com/Lucaslhm/Flipper-IRDB), CC0.
- **Iconos de aplicaciones:** [Simple Icons](https://simpleicons.org), CC0.
