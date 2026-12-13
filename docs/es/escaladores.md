[← Volver al índice](README.md)

# Escaladores, generación de fotogramas y Reflex

Radiante traza el mundo por debajo de la resolución de pantalla y un escalador lo lleva al tamaño final. FSR viene
incluido; DLSS y XeSS se descargan en el juego solo si los quieres, así el jar sigue siendo pequeño.

| | FSR | DLSS | XeSS |
|---|---|---|---|
| Incluido | Sí | Se descarga, ~115 MB | Se descarga, ~73 MB |
| GPU | Cualquiera | NVIDIA | Intel Arc recomendado; otras si el driver pasa la comprobación de XeSS |
| Sistema | Windows, Linux | Windows, Linux | Windows |
| Pipeline | RT-FSR | RT-DLSS | RT-XeSS |
| Generación de fotogramas | 2x | Hasta 4x en RTX 50 | — |

Los pipelines (y RT-Native, sin escalador) se describen en la
[sección Calidad](opciones/calidad-y-escalado.md#los-pipelines).

## Instalar DLSS o XeSS

**La primera vez**, a las GPUs NVIDIA se les ofrece DLSS y a las Intel XeSS: **Descargar**, **Ahora no** o **No volver
a preguntar**. La ventana se queda mientras se descarga y después el juego pide reiniciar, porque los escaladores se
cargan al arrancar. Lo mismo pasa con la actualización de uno ya instalado.

| Oferta | Descarga |
|---|---|
| ![Oferta de descargar DLSS al arrancar](../images/ui/download-offer.png) | ![Descarga de DLSS con barra de progreso](../images/ui/download-progress.png) |

**Después, desde los ajustes:** la lista **Pipeline** muestra lo que tu GPU puede usar aunque no esté instalado, como
`RT-DLSS (Instalar)` o `RT-DLSS (Requiere reinicio)`. Al elegir uno, la barra de abajo ofrece instalar, actualizar,
reiniciar o borrar.

![Selector de pipeline con (Instalar) y el botón de instalar DLSS](../images/ui/pipeline-install.png)

> [!NOTE]
> Los escaladores se cargan al arrancar el juego, así que instalar o borrar uno se hace fuera de un mundo y siempre
> termina en un reinicio.

Tras reiniciar, el primer menú pregunta si cambiar al pipeline nuevo. Si mantienes el actual, elige **RT-DLSS** o
**RT-XeSS** en la lista de Pipeline más tarde. Cuando una actualización de Radiante trae un DLSS o XeSS más nuevo, la
misma ventana ofrece actualizar; el instalado sigue funcionando mientras tanto.

Los archivos se guardan en la carpeta `radiante/` del juego y se comprueban con su SHA-256 antes de usarlos. Si una
descarga falla (casi siempre un firewall, un proxy o no hay conexión), FSR sigue funcionando: reintenta desde los
ajustes.

## Comparación

La misma vista con cada escalador. FSR y sin escalador también dibujan un cielo más claro, así que fíjate en las
texturas.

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
| **DLSS** | NVIDIA, con DLSS instalado | 4x en RTX 50, menos en tarjetas anteriores |
| **FSR** | Cualquiera, con cualquier escalador | 2x |
| **Auto** (por defecto) | DLSS si la GPU lo soporta, si no FSR | |

No fuerza V-Sync. No está disponible con **Salida HDR** activada.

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
