[← Volver al índice](README.md)

# Escaladores, generación de fotogramas y Reflex

Radiante traza el mundo por debajo de la resolución de pantalla y un escalador lo lleva al tamaño final. FSR viene
incluido. Los controladores NVIDIA recientes traen DLSS; si no, DLSS y XeSS se descargan en el juego solo si los
quieres, así el jar sigue siendo pequeño.

| | FSR | DLSS | XeSS |
|---|---|---|---|
| Incluido | Sí | En los controladores NVIDIA recientes; si no, se descarga, ~115 MB | Se descarga, ~73 MB |
| GPU | Cualquiera | NVIDIA | Intel Arc recomendado; otras si el driver pasa la comprobación de XeSS |
| Sistema | Windows, Linux | Windows, Linux | Windows |
| Ajuste Escalador | FSR | DLSS | XeSS |
| Generación de fotogramas | 2x | Hasta 4x en RTX 50 | — |

Las opciones (y Nativo, sin escalador) se describen en la
[sección Calidad](opciones/calidad-y-escalado.md#los-escaladores).

## Instalar DLSS o XeSS

**Con un controlador NVIDIA reciente no hay nada que instalar:** DLSS con Reconstrucción de Rayos funciona desde el primer
inicio con los archivos del propio controlador. **Versión de DLSS**, debajo de Escalador, elige de dónde sale:

| Versión de DLSS | | |
|---|---|---|
| **Controlador** (por defecto) | Sin descargar nada | Reconstrucción de Rayos, y la generación de fotogramas que admita la del controlador (2x con el 621.47) |
| **Más nueva** | Se descarga una vez, ~115 MB | La última de NVIDIA: más generación de fotogramas en RTX 50, y DLSS sin Reconstrucción de Rayos |

El cambio se usa desde el próximo inicio, y volver a Controlador conserva lo descargado. Quien ya había descargado DLSS
sigue con ese.

**La primera vez**, a las GPUs NVIDIA cuyo controlador no lo trae se les ofrece DLSS y a las Intel XeSS: **Descargar**, **Ahora no** o **No volver
a preguntar**. La ventana muestra cuánto ha llegado, a qué velocidad y cuánto falta; **Cancelar** la detiene y no deja
nada. Al terminar, **Usarlo ahora** cambia a él sin reiniciar el juego.

| Oferta | Descarga |
|---|---|
| ![Oferta de descargar DLSS al arrancar](../images/ui/download-offer.png) | ![Descarga de DLSS con barra de progreso](../images/ui/download-progress.png) |

**Después, desde los ajustes:** la lista **Escalador** muestra lo que tu GPU puede usar aunque no esté instalado, como
`DLSS (Instalar)`. Al elegir uno, justo debajo sale **Instalar** o **Actualizar**; **Borrar** está ahí con Avanzado
activado, y cambia a otro escalador si estabas usando el que borras. Todo funciona también dentro de un mundo.

![Selector de escalador con (Instalar) y la fila para instalarlo](../images/ui/pipeline-install.png)

> [!NOTE]
> Algunos controladores gráficos solo inician XeSS junto con el juego. Entonces sale como `(Requiere reinicio)`, y el
> siguiente inicio pregunta si quieres usarlo.

Cuando una actualización de Radiante trae un DLSS o XeSS más nuevo, la misma ventana ofrece actualizar. El que tienes
está cargado, así que el nuevo entra en el próximo inicio.

Los archivos se guardan en la carpeta `radiante/` del juego y se comprueban con su SHA-256 antes de usarlos. Si una
descarga falla (casi siempre un firewall, un proxy o no hay conexión), FSR sigue funcionando: reintenta desde los
ajustes.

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
| **DLSS** | NVIDIA, con DLSS del controlador o instalado | 4x en RTX 50, menos en tarjetas anteriores |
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
