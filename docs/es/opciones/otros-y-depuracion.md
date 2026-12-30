[← Ajustes](../opciones.md) · [Índice](../README.md)

# Otros y Depuración

![Ajustes de Radiante: Otros](../../images/ui/settings-other.png)

| Control | Rango / Valores | Por defecto | Qué hace |
|---|---|---|---|
| **Contorno del Bloque** | Activado/Desactivado | Desactivado | El contorno alrededor del bloque bajo la mira. |
| **Overlays de Otros Mods** | Activado / Desactivado | Activado | Deja que otros mods dibujen en el mundo trazado: esquemas y cajas de selección de Litematica, formas de MiniHUD, haces de waypoints, guías y marcadores. Se dibujan al modo de Minecraft, encima de la imagen trazada, tapados por el mundo donde deben. Apágalo si algún mod dibuja algo mal sobre el mundo. |
| **Fondo de Textos Flotantes** | Activado / Desactivado | Activado | Dibuja la placa translúcida detrás de los textos flotantes (tablas de clasificación, hologramas, carteles de servidores) como hace Minecraft, para que se lean mejor. Apagado muestra solo las letras. |
| **Bordes de Parallax Transparentes** | Activado/Desactivado | Desactivado | Con resource packs que tallan sus texturas (relieve/parallax), la parte tallada en los bordes exteriores de un bloque se vuelve transparente, como si de verdad estuviera recortada. Desactivado, esos bordes muestran el color del borde en vez de transparencia. |
| **Menú Táctil** | Activado / Desactivado | Desactivado; activado en un teléfono | Filas, flechas y deslizadores más grandes en los menús de Radiante, para usarlos con el dedo. Arrastra para desplazarte; mantén pulsado un ajuste para leer qué hace sin cambiarlo. |

Ninguno cuesta rendimiento. Arriba a la izquierda de la pantalla se muestra la versión de Radiante y la del conversor
de packs de Bedrock, para los reportes de errores.

## Depuración

Herramientas para ver qué hace el renderizador y para reportar problemas. La sección solo aparece
mientras **Avanzado** está activado.

| Control | Rango / Valores | Por defecto | Qué hace |
|---|---|---|---|
| **Vista de Depuración** | Desactivada, y las vistas del paquete en uso | Desactivada (no se guarda) | Muestra una de las imágenes internas del renderizador en lugar de la imagen, igual que `/radiante debug view <vista>`. Cambiarla recompila los shaders. |
| **Modo de Depuración SHaRC** | Desactivado, y las vistas de la caché | Desactivado | Muestra las vistas internas de la caché de luz en lugar de la imagen. |
| **Vista de Depuración HDR** | Activado/Desactivado, solo con la Salida HDR activada | Desactivado (no se guarda) | Tiñe de azul las partes SDR de la imagen. Mira [HDR](../hdr.md#comprobar-que-hdr-funciona-de-verdad). |
| **Tiempos de GPU en F3** | Activado / Desactivado | Activado | Muestra en la pantalla F3 el tiempo de cada pase de render y la escena: instancias TLAS, BLAS de entidades construidos por fotograma, secciones por construir y la memoria de vídeo del asignador propio del renderizador (la de Minecraft no cuenta). Ambos pueden ocultarse por separado en la pantalla de opciones de depuración (`F3` + `F6`). |
| **Registro de Depuración** | Activado / Desactivado | Activado | Escribe en `latest.log` el detalle de Radiante y del renderizador nativo (líneas `[native] ...`). Activado por defecto para que un solo log baste al reportar un problema. Los errores del renderizador llegan al log aunque lo apagues. |
| **Resumen para Reportes** | Copiar | | Copia las versiones, la GPU, el pipeline en uso y todos los ajustes del pipeline al portapapeles, y los escribe en el registro del juego. Pégalo en tu reporte. |
| **Captura A/B** | Capturar | | Cierra la pantalla (aplicando lo que cambiaste), y un segundo después guarda `screenshots/radiante_ab_<hora>.png` con un `.txt` del mismo nombre: el Resumen para Reportes, tiempos de GPU incluidos. Si el cambio recompila los shaders, espera a que termine y haz otra captura. |
| **Registros del Juego** | Abrir Carpeta | | Abre la carpeta con `latest.log`. |
| **Paquetes de Shaders** | Abrir Carpeta | | Abre la carpeta de la que se cargan los paquetes de shaders. |

### Vistas de depuración

<!-- compare -->
| Albedo | Normales |
|---|---|
| ![La vista Albedo: el color de cada superficie, sin luz](../../images/compare/debug-albedo.webp) | ![La vista Normales: hacia dónde mira cada superficie, en colores](../../images/compare/debug-normals.webp) |

| Vista | Muestra |
|---|---|
| Albedo, Normales, Rugosidad, Metálico, Emisión, Profundidad | La imagen del fotograma con ese nombre. |
| Vectores de Movimiento | Hacia dónde se movió cada píxel desde el último fotograma: gris es quieto, más rojo es a la derecha, menos rojo a la izquierda, más verde hacia abajo, menos verde hacia arriba; con 32 píxeles llega al color pleno. |
| Tipos de Superficie | Un color por tipo de superficie que ve la cámara: agua, lava, vidrio, hojas, plantas... |
| Mapa de Calor Any-hit | Cuántas veces se ejecutó un shader any-hit por píxel en el rayo de cámara: azul es 1, pasando por cian, verde y amarillo hasta rojo con 16 o más; negro es ninguna. Las zonas calientes cuestan tiempo de fotograma: superficies translúcidas apiladas o caras ocultas que cruza el rayo, como el terreno de Distant Horizons bajo los chunks reales. El terreno opaco nunca ejecuta uno, y en GPUs con micromapas de opacidad la mayoría de las hojas se resuelven sin él, así que ambos se ven negros. |
| Mapa de Calor de Rebotes | Cuántos rayos trazó cada píxel tras el rayo de cámara, en la misma escala. Muestra dónde los caminos se alargan, por ejemplo entre espejos. |
| Lluvia | Rojo: cuánto se moja la superficie. Verde: cuánto está abierta al cielo (con cualquier clima). Azul: agua estancada. Rojo y azul necesitan lluvia, y suben a medida que se acumula la humedad. El agua y el vidrio quedan en negro. |
| Luz Directa, Luz Indirecta | La luz ruidosa sobre superficies difusas antes del denoiser, comprimida al rango de la pantalla: directa de las luces, o tras rebotar. Una superficie cuyo camino tomó el lóbulo especular en ese fotograma se ve negra, así que es normal ver ruido. La lluvia oculta el sol, así que la Luz Directa se oscurece con ella. |
| Aporte de SHaRC | La luz que los caminos de cada píxel tomaron de la caché SHaRC, comprimida al rango de la pantalla, antes de la exposición, así que se ve tenue. Negro con SHaRC apagado, y casi negro al aire libre en terreno abierto, donde los rebotes se van al cielo y no consultan la caché; en interiores la mayoría de los píxeles la muestran. |
| Difuso sin Filtrar, Especular sin Filtrar | Las señales ruidosas de la primera superficie antes del denoiser, comprimidas al rango de la pantalla. Con NRD son las señales que lee NRD; DLSS Ray Reconstruction lee la imagen completa, y estas muestran la misma luz separada. |
| Luz de la Niebla, Transmitancia de la Niebla | Lo que hace la niebla por sí sola: la luz que añade (comprimida al rango de la pantalla) y cuánto de lo que hay detrás la atraviesa, blanco para todo, negro para nada. |

Con Radiante Flux no se ofrecen los mapas de calor, Lluvia, Aporte de SHaRC ni Especular sin Filtrar, porque no tiene nada
de eso. Su Luz Directa es la del sol y la luna, y su Luz Indirecta lleva dentro la de las lámparas.

Las vistas propias de un paquete de shaders aparecen después de estas, con sus nombres. La vista no
se guarda, así que vuelve a estar desactivada la próxima vez que abras el juego.
