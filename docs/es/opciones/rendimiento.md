[← Ajustes](../opciones.md) · [Índice](../README.md)

# Rendimiento

Para saber cuáles cambiar primero, ver [Calidad y rendimiento](../calidad-y-rendimiento.md).

![Ajustes de Radiante: Rendimiento](../../images/ui/settings-performance.png)

Los valores por defecto son los de radiante-pt, el aspecto Bedrock RTX ([bedrock-rtx.md](../bedrock-rtx.md)).

Rebotes de Luz, Reflejos en Espejos, Caché en Rebotes Profundos y Tablero en vidrio/agua son cómo reparte sus rayos Radiante
PT: con [Radiante Flux](calidad-y-escalado.md#los-trazadores) no hacen nada, y los ajustes propios de este están en Calidad.

| Control | Rango / Valores | Por defecto | Qué hace |
|---|---|---|---|
| **Rebotes de Luz** | 1 – 128 | 4 | Cuántas veces rebota la luz. De 4 a 2 ronda +50% FPS, pero la vista desde debajo del agua o a través del vidrio puede verse oscura. Con Caché en Rebotes Profundos activada, la luz difusa pasado el segundo rebote sale de la caché de radiancia, así que 3, 8 o 16 cuestan lo mismo que 4; sin ella, más de 4 cuesta mucho. Espejos y vidrio claro reciben rebotes extra por su cuenta. |
| **Reflejos en Espejos** | 0 – 64 | 8 | Cuántos reflejos dentro de reflejos se trazan además de los Rebotes de Luz: espejos enfrentados, vidrio tras vidrio, agua vista en un espejo. Solo cuentan superficies casi perfectamente lisas, así que necesita un resource pack PBR; el agua y el vidrio siempre cuentan. Solo cuesta FPS donde hay espejos enfrentados. |
| **Límite de Espejo** | 0% – 200% | 30% | Los metales al menos así de lisos se dibujan como espejos limpios y nítidos. 0% lo desactiva. |
| **Textura del Agua** | 0% – 100% | 10% | Cuánto de la textura de agua del resource pack se ve sobre la superficie, como la dibuja Bedrock RTX. 0% es agua clara y transparente, sin el patrón. |
| **Agua Turquesa Clara** | 0% – 100% | 0% | Cuánto se acerca el agua de cada bioma a un agua turquesa y clara: el rojo se absorbe en pocos bloques mientras el verde y el azul llegan a decenas, así que se ve el fondo y los rayos de luz a lo lejos. 0% es el agua del propio pack. |
| **Caché en Rebotes Profundos** | Activado / Desactivado | Activado | Tras el primer rebote, la luz sale de la caché de radiancia en vez de seguir trazando, y las superficies rebotadas no buscan luces de bloque, como Bedrock RTX. Mucho más rápido con muchas luces; la luz rebotada puede verse algo más suave. En gris cuando la caché de radiancia (Usar SHaRC, Avanzado) está desactivada. |
| **Agua en Tablero** | Activado / Desactivado | Desactivado | Cada píxel de agua traza su reflejo o lo que hay debajo, alternando en tablero de ajedrez, y toma lo otro de los píxeles vecinos: un rayo por píxel en lugar de dos, como Bedrock RTX. Más rápido con mucha agua a la vista, algo menos nítido. El cristal no cambia, porque ya usa un solo rayo. |
| **Relieve de Texturas** (parallax) | Activado / Desactivado | Activado | Profundidad en texturas de resource packs con mapas de altura — ladrillos y piedras resaltan. Desactivado: texturas planas y algo más rápido. Sin un pack con mapas de altura, este control no cambia nada visualmente. |
| **FPS en Segundo Plano** | Desactivado – 60 | 15 | Los fotogramas por segundo como máximo mientras Minecraft está en pantalla pero otra ventana tiene el foco, para que la tarjeta gráfica descanse en vez de trazar a plena carga. Desactivado quita el límite. |
| **Mantener Fresco el Teléfono** (solo en teléfonos) | Activado / Desactivado | Activado | Los fotogramas por segundo siguen al calor: 60 con el teléfono fresco y 30 cuando este empieza a frenar su GPU. Si ni 30 caben, el mundo se dibuja más pequeño y se estira a la pantalla. Desactivado, el juego va tan rápido como puede hasta que el teléfono se calienta, y entonces el propio teléfono lo frena mucho más que esto. El límite de FPS de Minecraft sigue valiendo si es menor. |
| **Profundidad del Relieve** (avanzado) | 0% – 200% | 100% | Cuánto hunde Relieve de Texturas las texturas: cada pack hace sus mapas de altura para una profundidad distinta, y aquí se corrige uno que se ve demasiado hondo o demasiado plano. 0% es plano (el mapa de normales sigue). En gris con Relieve de Texturas desactivado. No cuesta nada. |
| **Materiales de Packs Bedrock** | Activado / Desactivado | Activado | Packs Bedrock RTX (`.mcpack`): metal, rugosidad y lo que brilla se leen directo de los mapas MER del pack con todo su detalle, como en Bedrock, en vez de la copia convertida (las vetas de los minerales y los bordes de metal conservan sus reflejos). No afecta a packs Java. |
| **Calidad de Niebla Volumétrica** | 4 – 32 muestras | 16 | Muestras por rayo del estilo de niebla Radiante (ver [Cielo y Agua](cielo-niebla-agua.md)). Menos es más rápido y algo más ruidoso; 32 cuesta cerca de un 30% más que 16. En gris con el estilo Froxel o con el volumen de niebla de Bedrock, que no la usan. |
| **Construcción de Chunks** | Automática · Manual | Automática | Automática ajusta la construcción de chunks a tu CPU (de 1 a 6 hilos, de 4 a 12 secciones por lote y lotes) para que no le quite recursos al juego mientras cargan chunks. Manual muestra los tres sliders de abajo. |
| **Hilos de Chunks** | 1 – la mitad de tus núcleos lógicos | Lo que elige Automática para tu CPU | Hilos de CPU que convierten los chunks cargados en geometría de trazado de rayos. Más hilos cargan las áreas nuevas más rápido al volar o teletransportarte, pero compiten con el juego (y, en un solo jugador, con el servidor integrado generando esos mismos chunks) por la CPU. Bájalo si el juego se traba al cargar terreno; súbelo si los chunks tardan visiblemente en aparecer. |
| **Tamaño de Lote de Chunks** | 1 – 64 | Lo que elige Automática para tu CPU | Cuántas secciones de chunk se envían a la GPU en una sola construcción de la estructura de aceleración. Más alto llena el mundo más rápido pero puede causar picos de tiempo de fotograma al cargar; más bajo es más suave pero tarda más en ponerse al día. |
| **Lotes de Chunks** | 1 – 64 | Lo que elige Automática para tu CPU | Cuántas de esas construcciones pueden estar en curso en la GPU a la vez. Más alto carga más rápido en GPUs potentes y usa más memoria de vídeo; bájalo si notas tirones o te quedas sin VRAM. |
| **Emisión de Bloques** | Activado / Desactivado | Activado | Los bloques que emiten luz (antorchas, lava, piedra luminosa…) iluminan el mundo a su alrededor. Desactivarlo ahorra algo de rendimiento, pero entonces las fuentes de luz solo brillan ellas mismas — Muestreo de Luz de Bloques y ReSTIR (en [Iluminación](iluminacion.md)) lo necesitan. |

## Iluminación avanzada de las manos

Activa **Avanzado** y abre **Renderizador** para encontrar **Muestras de iluminación de las manos**
(1–8, por defecto **3**). Controla las muestras de iluminación indirecta de ambas manos y los objetos
en primera persona. Menos muestras reducen el trabajo de la GPU pero añaden ruido, sobre todo en mapas
y objetos grandes; más muestras suavizan la iluminación y cuestan más rendimiento.
Guarda el cambio con Aplicar. El valor se conserva en los ajustes del paquete de shaders y se actualiza
sin recompilar shaders. Las muestras de iluminación del mundo y el límite de rebotes no cambian.

## Por qué el máximo de Hilos de Chunks es la mitad de tus núcleos

No es un número arbitrario: en una CPU de 24 hilos, medir con 20 hilos de construcción bajó los FPS
de 120 a unos 65 durante varios segundos después de cada teletransporte, mientras que 4 hilos
mantuvo el juego por encima de 110 FPS y cargó el área igual de rápido. Más hilos de los que tu CPU
puede dar sin quitárselos al renderizado solo hacen que el juego vaya peor, no que cargue antes.
