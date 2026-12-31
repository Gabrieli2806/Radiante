[← Volver al índice](README.md)

# Solución de problemas

Busca tu problema abajo. Si ninguno encaja, mira [¿Sigue sin funcionar?](#sigue-sin-funcionar)

**Contenido:** [El log](#primero-el-log) · [Al arrancar](#al-arrancar) · [Escaladores](#escaladores) ·
[Generación de fotogramas, Reflex y HDR](#generación-de-fotogramas-reflex-y-hdr) · [Imagen y velocidad](#imagen-y-velocidad) ·
[Linux](#linux) · [¿Sigue sin funcionar?](#sigue-sin-funcionar)

## Primero: el log

Todo lo que dicen Radiante y su renderizador va a `logs/latest.log`, en líneas con `Radiante` y `[native]`. Busca
esas primero. Ese archivo basta para reportar un problema.

## Al arrancar

### El juego está en OpenGL

Radiante necesita Vulkan. La pantalla "Radiante: se necesita Vulkan" ofrece **Cambiar a Vulkan**; reinicia después.
También puedes poner la API gráfica en "Predeterminada" o "Preferir Vulkan" en los ajustes de vídeo.

Si Minecraft pasó a OpenGL por su cuenta tras un arranque fallido (o porque se abrieron dos instancias a la vez),
"Radiante: reinicia el juego" lo avisa. Solo dura esa sesión: reinicia, una instancia a la vez.

### "Radiante: no pudo iniciar"

El renderizador no arrancó esta vez, casi siempre porque se abrieron varias instancias de Minecraft a la vez o faltó
memoria de vídeo. Cierra las demás instancias y reinicia. Si se repite, el log dice por qué.

### Mi GPU no soporta trazado de rayos

"Radiante: trazado de rayos no disponible" significa que la GPU o el driver no anuncian
`VK_KHR_ray_query`. Revisa los [requisitos](primeros-pasos.md#gpu) y actualiza el driver. En Linux también
pasa cuando el juego usa Vulkan por software (`llvmpipe`): ver [Linux](#linux). Puedes seguir jugando con el
renderizador de Minecraft.

Un teléfono necesita lo mismo: ver [Android](primeros-pasos.md#android-experimental).

### "Radiante: modo seguro"

Cuando la GPU falla (el driver se reinicia, el juego se cierra con el dispositivo perdido) en dos sesiones seguidas,
la siguiente arranca en modo seguro: los ajustes de una instalación nueva (pipeline, paquete de shaders incluido con
sus valores por defecto) sin generación de fotogramas. Si no tocas nada, no se guarda nada y tus ajustes vuelven al
arrancar de nuevo. Para cambiar el ajuste que falla, cámbialo en esa sesión y pulsa **Aplicar** (o elige un paquete
de shaders): el modo seguro termina y se guarda lo que aplicaste. Una sesión que cierra el juego con normalidad, o
que juega unos diez minutos sin fallos, pone la cuenta a cero. Si los fallos vuelven, apaga lo último que cambiaste
(un escalador, la generación de fotogramas, un paquete de shaders) y actualiza el driver. La cuenta está en
`radiante/gpu_crashes.properties`.

### Mundo negro

Busca `[native]` en el log: el renderizador dice qué falló. Un error que se repite cada fotograma sale una vez, con
su número de repeticiones. En Linux, ver [Linux](#linux).

## Escaladores

| Problema | Causa y solución |
|---|---|
| DLSS no está en la lista de Escalador | DLSS es solo de NVIDIA RTX y viene con el controlador gráfico: actualízalo. Si hay una carpeta `radiante/dlss-custom`, bórrala para volver a usar el DLSS del controlador. |
| XeSS no aparece | Radiante no lo trae: [añade su archivo](escaladores.md#añadir-xess). Es solo de Windows, y en GPUs que no son Intel el driver tiene que pasar la comprobación de XeSS. |
| No puedo apagar la Reconstrucción de Rayos, o la generación de fotogramas de DLSS se queda en 2x | Es todo lo que tiene el DLSS del controlador. [Usa un DLSS más nuevo](escaladores.md#avanzado-un-dlss-más-nuevo). |
| «Tu controlador gráfico es demasiado antiguo para este DLSS», o en la 1.5.0 y anteriores el cielo negro, parpadeos o el mundo en verde y azul chillones | El controlador de NVIDIA es más antiguo de lo que pide DLSS. Actualízalo; mientras tanto el juego sigue con otro escalador. En la 1.5.0 y anteriores, elige FSR en Escalador. |
| Tenía DLSS descargado y ahora juego con FSR | Tu controlador no trae DLSS. Actualízalo, o cámbiale el nombre a la carpeta `radiante/dlss` por `dlss-custom`. |

Más en [Escaladores](escaladores.md).

## Generación de fotogramas, Reflex y HDR

- **Generación de Fotogramas dice FSR en una RTX:** la generación de DLSS que trae el controlador de NVIDIA es demasiado antigua
  para usarse (310.2.1 en el 621.47). FSR da el mismo 2x. Para usar DLSS, [añade los archivos de NVIDIA](escaladores.md#avanzado-un-dlss-más-nuevo).
- **No aparece Reflex:** necesita una GPU NVIDIA y un driver reciente (`VK_NV_low_latency2`).
- **HDR no cambia nada:**
  1. Pulsa **Aplicar**: Salida HDR empieza entonces, sin reiniciar.
  2. Activa HDR en Windows para ese monitor (Configuración → Sistema → Pantalla → HDR). Que el monitor lo soporte no
     basta.
  3. Si tras reiniciar el ajuste dice "Activado, pero aún no funciona", el problema es el paso 2.

## Imagen y velocidad

- **Va lento:** ver [Calidad y rendimiento](calidad-y-rendimiento.md). Empieza por el nivel de Calidad, luego el modo
  del escalador y la distancia de render.
- **La imagen se ve mal tras cambiar ajustes:** mantén **Ctrl** y pulsa **Recompilar Shaders** (abajo a la izquierda
  en los ajustes) para aplicar y compilar los shaders de nuevo.
- **Quiero los ajustes de una instalación nueva:** **Restablecer valores**, abajo a la izquierda en los ajustes.
- **El terreno de Distant Horizons se ve raro:** baja la distancia de Distant Horizons y vuelve a mirar. Ver
  [Distant Horizons](distant-horizons.md).

## Linux

Radiante funciona en Linux x86-64 con el mismo jar que en Windows. Necesita:

- **glibc 2.35 o más nueva** (Ubuntu 22.04, Debian 12, Fedora 36, Arch...).
- **El driver Vulkan real de tu GPU:** el de NVIDIA, o Mesa (RADV, ANV) con trazado de rayos. `vulkaninfo --summary`
  tiene que mostrar tu GPU, no `llvmpipe`.
- **Java 25.**

DLSS funciona en Linux; XeSS no (no hay runtime para Linux).

### Launchers Flatpak

Los launchers instalados como Flatpak (Prism, Modrinth...) corren en un sandbox que tiene que ver tu driver. En
NVIDIA necesita la extensión GL que coincida **exactamente** con el driver del sistema:

```sh
cat /sys/module/nvidia/version                                       # p. ej. 595.91.07
flatpak install flathub org.freedesktop.Platform.GL.nvidia-595-91-07 # los puntos pasan a guiones
flatpak run --command=vulkaninfo <id-del-launcher> --summary         # comprobar dentro del sandbox
```

Repítelo tras cada actualización del driver. Los launchers que no son Flatpak no necesitan nada más.

### Qué dice el log

| Línea del log | Qué significa y qué hacer |
|---|---|
| `Using graphics device: llvmpipe` | No usa el driver de la GPU. Ver Flatpak arriba. |
| `GLIBC_2.xx not found` | La distribución es demasiado antigua. |
| `UnsatisfiedLinkError` | No se pudo cargar el renderizador. Borra `libprismrt.so` de la carpeta `radiante/` del juego y vuelve a abrirlo. |
| `FSR3 CreateContext failed` | Un renderizador compilado sin los arreglos de Linux. Usa una versión publicada. |
| Se cierra justo después de `Enabling optional FeatureSet`, sin informe de error | La biblioteca de DLSS de NVIDIA se quedaba sin pila en los hilos de Java. Arreglado en la 1.5.0; en la 1.4.0 y anteriores añade `-Xss4M` a los argumentos de Java del launcher. |

Wayland y X11 funcionan los dos. Si ves pantalla negra o parpadeo al cambiar de ventana, prueba el launcher en
X11/XWayland. Comprueba también que el launcher abre la instancia que crees: Modrinth en Flatpak y fuera de Flatpak
usan carpetas distintas, y el `gameDir` del log dice cuál se está ejecutando.

## ¿Sigue sin funcionar?

Pregunta en [Discord](https://discord.gg/DhBbAzugZ9) o abre un
[issue](https://github.com/Gabrieli2806/Radiante/issues/new/choose) con tu `latest.log`, GPU, sistema y loader. Mira
antes los [issues abiertos](https://github.com/Gabrieli2806/Radiante/issues).
