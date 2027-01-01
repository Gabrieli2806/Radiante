[← Volver al índice](README.md)

# Escaladores, generación de fotogramas y Reflex

Radiante traza el mundo por debajo de la resolución de pantalla y un escalador lo lleva al tamaño final. FSR viene
incluido, y DLSS viene con el controlador gráfico de NVIDIA. Radiante no descarga nada.

| | FSR | DLSS | XeSS |
|---|---|---|---|
| De dónde sale | Incluido | Tu controlador NVIDIA | Un archivo que añades tú ([cómo](#añadir-xess)) |
| GPU | Cualquiera | NVIDIA RTX | Intel Arc recomendado; otras si el driver pasa la comprobación de XeSS |
| Sistema | Windows, Linux | Windows; en Linux si el driver lo trae, o [con los archivos de NVIDIA](#avanzado-un-dlss-más-nuevo) | Windows |
| Ajuste Escalador | FSR | DLSS | XeSS |
| Generación de fotogramas | 2x | Con [los archivos de NVIDIA](#avanzado-un-dlss-más-nuevo): 2x en RTX 40, más en RTX 50 | — |

La lista **Escalador** solo muestra lo que funciona en tu equipo. Las opciones (y Nativo, sin escalador) se describen en la
[sección Calidad](opciones/calidad-y-escalado.md#los-escaladores).

## DLSS del controlador

No hay nada que instalar ni elegir: con un controlador NVIDIA reciente, DLSS con Reconstrucción de Rayos funciona desde el
primer inicio. Si DLSS no sale en la lista con una tarjeta RTX, actualiza antes el controlador.

| Lo que trae el controlador | |
|---|---|
| Reconstrucción de Rayos | Sí |
| Generación de fotogramas | Todavía no: la que trae el 621.47 es demasiado antigua para usarse. La de FSR ocupa su lugar |
| DLSS sin Reconstrucción de Rayos | No: entonces **Reconstrucción de Rayos** no sale en los ajustes |

## Avanzado: un DLSS más nuevo

Puedes hacer que Radiante use archivos de DLSS tuyos en lugar de los del controlador: una versión más nueva, más generación de
fotogramas en RTX 50, o DLSS sin Reconstrucción de Rayos.

1. Consigue los archivos en el [repositorio de DLSS de NVIDIA](https://github.com/NVIDIA/DLSS), carpeta
   `lib/Windows_x86_64/rel` (Linux: `lib/Linux_x86_64/rel`).
2. Cierra el juego y crea la carpeta `radiante/dlss-custom` dentro de la carpeta del juego.
3. Copia ahí los archivos:

   | Archivo (Windows) | Archivo (Linux) | Qué es |
   |---|---|---|
   | `nvngx_dlssd.dll` | `libnvidia-ngx-dlssd.so.*` | Reconstrucción de Rayos |
   | `nvngx_dlss.dll` | `libnvidia-ngx-dlss.so.*` | DLSS sin Reconstrucción de Rayos |
   | `nvngx_dlssg.dll` | `libnvidia-ngx-dlssg.so.*` | Generación de fotogramas |

4. Abre el juego. El registro (`logs/latest.log`) dice qué DLSS se usa y su versión.

Pon los tres: mientras la carpeta tenga archivos de NVIDIA, los del controlador no se usan. Para volver a los del controlador,
borra la carpeta. Estos archivos son de NVIDIA y tienen su licencia; Radiante no los comprueba ni los actualiza, así que si
DLSS deja de funcionar después de un cambio, borra primero la carpeta.

> [!NOTE]
> Radiante 1.5.0 y anteriores podían descargar DLSS en `radiante/dlss`. Esa carpeta ya no se usa: bórrala, o cámbiale el
> nombre a `dlss-custom` para seguir usando esos archivos.

## Añadir XeSS

XeSS es de Intel, para Windows, y Radiante no lo trae. Para usarlo, coge `libxess.dll` del
[SDK de XeSS de Intel](https://github.com/intel/xess/releases) (carpeta `bin`), ponlo en la carpeta `radiante` del juego y
vuelve a abrir el juego. **XeSS** sale entonces en la lista Escalador, si tu controlador gráfico puede con él. El `libxess.dll`
que descargó un Radiante anterior sigue funcionando.

## Comparación

La misma vista con cada escalador: fíjate en las hojas, en las líneas del bloque de hierro y en sus reflejos.

<!-- compare -->
| DLSS Quality | DLSS Ultra Performance |
|---|---|
| ![DLSS Quality](../images/compare/upscalers-dlss-quality.webp) | ![DLSS Ultra Performance](../images/compare/upscalers-dlss-ultra-performance.webp) |
| **FSR 3** | **Sin escalador** |
| ![FSR 3](../images/compare/upscalers-fsr.webp) | ![Sin escalador](../images/compare/upscalers-none.webp) |

## Generación de fotogramas

Genera fotogramas extra entre los renderizados: movimiento más fluido en un monitor de alta frecuencia, a cambio de
algo de latencia. Está en la sección Calidad y se aplica sin reiniciar.

| Tipo | GPU | Hasta |
|---|---|---|
| **DLSS** | NVIDIA RTX 40 o posterior, con [los archivos de NVIDIA](#avanzado-un-dlss-más-nuevo) | 2x; 4x y más en RTX 50 |
| **FSR** | Cualquiera, con cualquier escalador | 2x |
| **Auto** (por defecto) | DLSS si la GPU lo soporta, si no FSR | |

No fuerza V-Sync, y funciona también con **Salida HDR**.

La pantalla F3 muestra los dos ritmos en su primera línea: la cuenta de Minecraft son los fotogramas renderizados,
seguida de los fotogramas en pantalla y el multiplicador (`35 fps (71 on screen, frame generation 2x)`). Cada paso
cuesta algo de los FPS renderizados, cerca de un 5% a 2x y un 10% a 4x en una vista limitada por la GPU.

![Pantalla F3 con generación de fotogramas a 2x](../images/ui/frame-generation-f3.png)

## NVIDIA Reflex

Evita que la CPU encole fotogramas por delante de la GPU, así lo que haces llega antes a la pantalla. Déjalo activado
también con generación de fotogramas, que añade latencia propia: ahí quita menos, porque la generación ya impide que la
CPU se adelante. Necesita una GPU NVIDIA con un driver
reciente (`VK_NV_low_latency2`); en otras el ajuste no aparece. Funciona en Windows y Linux, con cualquier pipeline,
sin reiniciar.

**Activado + Boost** además mantiene altos los relojes de la GPU mientras espera a la CPU. Eso quita un poco más de
retardo cuando es la CPU la que frena el juego (una escena ligera, ajustes bajos); con trazado de rayos la que manda
casi siempre es la GPU, así que **Activado** da casi la misma latencia con menos consumo y calor. Medido en una RTX
5070 en una habitación con antorchas a 1080p (unos 36 fps): Desactivado unos 54 ms, Activado unos 31 ms, Activado +
Boost unos 33 ms; en una vista ligera a unos 280 fps: Desactivado 7 ms, Activado 5,3 ms, Activado + Boost 5,0 ms. La
pantalla F3 muestra la latencia que mide el driver (**PC latency**: desde que empieza un fotograma hasta que la GPU lo
termina, sin el retardo propio de la pantalla). Con generación de fotogramas muestra en su lugar el tiempo hasta el
present del fotograma renderizado, que sale después de los generados; en la misma habitación, Reflex Desactivado /
Activado / Activado + Boost midió 46 / 37 / 41 ms a 2x y 57 / 52 / 54 ms a 4x, frente a 28 / 6 / 5 ms con esa misma
medida sin generación. Unos ajustes de antes
de esta opción con Reflex activado pasan a Activado + Boost, que es lo que hacía entonces.
