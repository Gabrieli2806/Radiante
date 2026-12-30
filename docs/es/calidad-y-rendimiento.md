[← Volver al índice](README.md)

# Calidad y rendimiento

Cómo ganar FPS y qué ajusta cada nivel de calidad. Cada control de la sección Rendimiento, uno por uno, está en
[opciones/rendimiento.md](opciones/rendimiento.md).

## Empieza con Optimizar para mi GPU o el nivel de Calidad

Pulsa **Optimizar para mi GPU** en la barra lateral izquierda de los ajustes de Radiante (`F6`) dentro de un mundo: Radiante oculta el menú medio segundo para medir el tiempo real de pases en la GPU y el presupuesto de memoria de vídeo (`VK_EXT_memory_budget`) a la resolución actual de tu ventana, y deja preparados el mejor pipeline de escalado (DLSS con Reconstrucción de Rayos en tarjetas NVIDIA compatibles, XeSS en Intel Arc, FSR en el resto), el nivel de calidad, la distancia de renderizado, el detalle de texturas, NVIDIA Reflex y los hilos de chunks automáticos. Pulsa **Aplicar** (o **Aceptar**) para guardar el ajuste, o **Deshacer** para volver atrás. Si lo pulsas desde el menú principal antes de entrar a un mundo, estima según tu modelo de GPU, resolución y VRAM.

El selector **Calidad**, arriba en la [sección Calidad](opciones/calidad-y-escalado.md), ajusta de una vez los
controles que más cuestan, en combinaciones ya probadas:

| Nivel | Modo del escalador | Niebla Volumétrica | Nubes | Distancia de render | Rebotes de Luz | Relieve de Texturas | Calidad de niebla |
|---|---|---|---|---|---|---|---|
| **Baja** | Ultra Performance | No | No | 8 chunks | 2 | No | 8 muestras |
| **Media** | Performance | No | Vanilla | 12 chunks | 2 | No | 8 muestras |
| **Alta** | Balanced | Sí | Vanilla | 16 chunks | 3 | Sí | 16 muestras |
| **Ultra** | Quality | Sí | Vanilla | 24 chunks | 4 | Sí | 24 muestras |

Con [Radiante Flux](opciones/calidad-y-escalado.md#los-trazadores) como Trazador, estos ocupan el lugar de los Rebotes de
Luz:

| Nivel | Luz a Resolución Completa | Rayos de Luz Suave | Actualizaciones de Luz | Sombras Nítidas en Reflejos |
|---|---|---|---|---|
| **Baja** | No | 1 | 8 | No |
| **Media** | No | 1 | 32 | Sí |
| **Alta** | Sí | 1 | 64 | Sí |
| **Ultra** | Sí | 2 | 128 | Sí |

Un nivel se ve igual en todos los sistemas. Un teléfono pone más bajas dos cosas, por su memoria y su calor: la distancia
de render (4, 6, 8 y 10 chunks) y el modo del escalador (Ultra Performance, y Performance en Ultra).

Un nivel decide lo bien que se dibuja la imagen, nunca su estilo: hasta Ultra conserva las nubes y el agua de Minecraft.
Las nubes volumétricas y las olas realistas son un extra, [Nubes y Agua Realistas](opciones/extras.md#mundo), que ningún
nivel activa ni desactiva.

El Muestreo de Luz de Bloques queda activado en todos los niveles. El modo se aplica al escalador que uses (Modo DLSS,
o Modo de Escalado con FSR y XeSS). Cambiar uno de estos controles a mano muestra **Personalizada**; una instalación
nueva también puede mostrarlo, porque los valores por defecto no coinciden con ningún nivel.

<!-- compare -->
| Baja | Ultra |
|---|---|
| ![Baja](../images/compare/quality-low.webp) | ![Ultra](../images/compare/quality-ultra.webp) |

## Lo que más cuesta

Medido en una escena, desde DLSS Ultra Performance (~150 fps) o Balanced (~80 fps):

| Control | Coste | Notas |
|---|---|---|
| **Modo del escalador** | Performance −45%, Quality −65% (desde Ultra Performance) | La palanca más grande. Tócala primero. |
| **Rebotes de Luz** (4 por defecto) | De 4 a 2 gana ~55% | Poco cambio visible, pero la vista desde debajo del agua puede verse oscura. Con **Caché en Rebotes Profundos** (activado), más de 4 cuesta casi lo mismo que 4. |
| **Distancia de render** | 24 chunks cuesta ~30% más que 16 | |
| **Niebla Volumétrica** | ~10% | 32 muestras cuestan ~30% más que 16. |
| **Muestreo de Luz de Bloques** | ~20% | Sin él hay mucho más ruido de noche y en cuevas. Suele merecer la pena dejarlo. |
| **Relieve de Texturas, Nubes** | Unos pocos % cada uno | Lo último que tocar. |

La Luz del Objeto en Mano y la Sombra en Primera Persona no cuestan nada medible.

### Las opciones de vídeo de Minecraft

Con el trazado de rayos activo, estas no cambian ni la imagen ni el tiempo por fotograma (medido el 2026-11-12,
activadas y desactivadas, el tiempo de GPU de cada pase igual dentro del ruido). Déjalas como prefieras para cuando el
trazado esté apagado:

- **Iluminación suave**: la luz trazada la sustituye.
- **Sombras de entidades**: no se dibuja la sombra redonda bajo los mobs; proyectan sus propias sombras.
- **Niveles de mipmap**, **Filtrado de texturas** y su anisotropía: el trazador elige el detalle de cada textura según
  su propia medida del tamaño del píxel sobre la superficie.
- **Transparencia mejorada**: los bloques transparentes se trazan en orden de todos modos.
- **Aparición gradual de chunks** y **Prioridad de actualización de chunks**: el mundo trazado construye sus chunks con
  sus propios hilos (ver Hilos de Chunks).
- **Hojas recortadas**: las hojas siguen dejando ver a través en ambos casos.

**Mezcla de biomas** sí se aplica: los colores de la hierba, el follaje y el agua son los de Minecraft.

## Problemas concretos

**Falta memoria de vídeo:** baja **Lotes de Chunks** (sección Rendimiento) y la distancia de render. La distancia de
Distant Horizons también usa VRAM.

**Tirones al volar o teletransportarse:** sube **Hilos de Chunks** si la CPU tiene margen, pero no más de la mitad de
tus núcleos lógicos ([por qué](opciones/rendimiento.md#por-qué-el-máximo-de-hilos-de-chunks-es-la-mitad-de-tus-núcleos)).
Si el tirón llega cuando se construyen los chunks, baja **Tamaño de Lote de Chunks**.

**El primer mundo tras una actualización tarda en abrir:** los shaders se compilan otra vez tras una actualización o
un driver nuevo, de unos segundos a un minuto. Radiante lo empieza en el menú principal con un aviso de progreso y lo
recuerda en `radiante/warmup.properties`. Borrar `radiante/cache` hace que se repita.

## Generación de fotogramas

Con 60+ FPS reales en un monitor de 144 Hz o más,
[la generación de fotogramas](escaladores.md#generación-de-fotogramas) da más fluidez sin bajar la calidad, a cambio
de algo de latencia que Reflex compensa. FSR funciona en cualquier GPU (2x); DLSS en NVIDIA (hasta 4x en RTX 50).

## Números de referencia

Un ajuste documentado para GPUs de gama media (una RTX 3060 o RX 6700 a 60 fps, 12 chunks) se sigue en el
[issue #21](https://github.com/Gabrieli2806/Radiante/issues/21). Comparte tus números en
[Discord](https://discord.gg/DhBbAzugZ9).
