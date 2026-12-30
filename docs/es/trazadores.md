[← Volver al índice](README.md)

# Radiante Flux y Radiante PT

Radiante tiene dos trazadores: dos formas de calcular la misma luz. Se elige uno en **Trazador**, en la sección
[Calidad](opciones/calidad-y-escalado.md) de los ajustes.

- **Radiante Flux** es el actual. Da muchos más fotogramas por segundo con casi el mismo aspecto, y las funciones nuevas se
  hacen para él.
- **Radiante PT (obsoleto)** es el primero, el path tracer con el que nació Radiante. Sigue funcionando y puedes seguir
  usándolo, pero ya no recibe funciones nuevas.

> [!NOTE]
> En la versión 1.4.0 el juego todavía empieza con Radiante PT y llama experimental a Flux. Desde la próxima versión, una
> instalación nueva empieza con Flux y el menú avisa de que PT está obsoleto. Una instalación que ya usa PT lo conserva hasta que
> lo cambies.

## El mismo sitio con cada uno

Una cueva con luz de fuera:

<!-- compare -->
| Radiante PT (obsoleto) | Radiante Flux |
|---|---|
| ![Una cueva frondosa al amanecer, dibujada por Radiante PT](../images/compare/tracer-lush-pt.webp) | ![La misma cueva, dibujada por Radiante Flux](../images/compare/tracer-lush-flux.webp) |

Agua y árboles al aire libre:

<!-- compare -->
| Radiante PT (obsoleto) | Radiante Flux |
|---|---|
| ![Un lago en la taiga, dibujado por Radiante PT](../images/compare/tracer-lake-pt.webp) | ![El mismo lago, dibujado por Radiante Flux](../images/compare/tracer-lake-flux.webp) |

Metal y reflejos:

<!-- compare -->
| Radiante PT (obsoleto) | Radiante Flux |
|---|---|
| ![Bloques de metal, dibujados por Radiante PT](../images/compare/tracer-metals-pt.webp) | ![Los mismos bloques, dibujados por Radiante Flux](../images/compare/tracer-metals-flux.webp) |

Son capturas de una partida, no fotos: con DLSS en Rendimiento Ultra y Reconstrucción de Rayos, a 1920x1080 en una RTX 5070. En el
lago, un fotograma le costó a la tarjeta gráfica **8,3 ms con Radiante PT y 3,1 ms con Flux**. Cuánto ganas depende del sitio, los
ajustes y la tarjeta.

## Cuál usar

| | Radiante Flux | Radiante PT (obsoleto) |
|---|---|---|
| Luz | Muy parecida a la de PT, con menos trabajo por píxel | La más precisa |
| Velocidad | Mucho más rápido | El más lento |
| El ruido lo limpia | El propio Flux, o la Reconstrucción de Rayos de DLSS | La Reconstrucción de Rayos de DLSS, o NRD |
| Funciona en | Cualquier GPU con ray queries, también teléfonos Android | GPUs con pipelines de trazado de rayos |
| Funciones nuevas | Sí | No |

**Usa Flux** para jugar. **Usa PT** si un paquete de shaders lo pide, o para comparar la luz con la más precisa.

## Cómo se cambia

1. Abre los ajustes con `F6` y quédate en **Calidad**.
2. Cambia **Trazador** y pulsa **Aplicar**. Los shaders se compilan unos segundos mientras sigues jugando.

Los escaladores, la generación de fotogramas, el HDR y los paquetes de recursos funcionan igual con los dos. Si la fila no
aparece, tu tarjeta gráfica solo puede con uno, y es el que está en uso.

## Cómo funcionan

Los dos siguen rayos de luz por el mundo real del juego, no por lo que hay en pantalla. Por eso lo que tienes detrás se ve en
un espejo e ilumina la habitación.

- **Radiante PT** lanza un rayo desde cada píxel y lo sigue de superficie en superficie, unos pocos rebotes por fotograma. El
  resultado es exacto y tiene mucho grano, y un denoiser (la Reconstrucción de Rayos de DLSS o NRD) lo convierte en una imagen
  limpia.
- **Radiante Flux** reparte el trabajo en pasos pequeños: lo que ve la cámara, el sol, las lámparas, la luz suave, los reflejos.
  Guarda la luz que ya calculó en las caras de los bloques que te rodean y la vuelve a usar en el siguiente fotograma, así que
  traza menos rayos y la imagen sale limpia.

## Lo que Flux hace a su manera

- **Los Rebotes de Luz, ReSTIR, la caché de luz y el Agua en Tablero** son de Radiante PT. Con Flux esos ajustes no hacen nada:
  se ocultan, o salen en gris con **Avanzado** activado.
- Flux tiene [ajustes propios](opciones/calidad-y-escalado.md): Luz a Resolución Completa, Rayos de Luz Suave, Actualizaciones de
  Luz y Sombras Nítidas en Reflejos. El nivel de calidad los ajusta por ti.
- **Los paquetes de shaders** hechos sobre Radiante funcionan con los dos. Uno que trae su propio path tracer lo dibuja PT, aunque
  hayas elegido Flux, y la pantalla de paquetes lo dice.
- **El modo foto**, con su Denoiser desactivado, hace la imagen de referencia de PT juegues con el que juegues.

El diseño de Flux, paso a paso, está en la [documentación para desarrolladores](../dev/flux.md), en inglés.
