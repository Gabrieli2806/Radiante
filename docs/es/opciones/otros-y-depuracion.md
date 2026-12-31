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
| Luz Directa, Luz Indirecta | La luz ruidosa sobre las superficies antes de limpiarla, comprimida al rango de la pantalla. La directa es la del sol y la luna, así que se oscurece con la lluvia; la indirecta es la luz suave, con la de las lámparas dentro. |
| Difuso sin Filtrar | Toda esa luz junta, antes de limpiarla. |
| Luz de la Niebla, Transmitancia de la Niebla | Lo que hace la niebla por sí sola: la luz que añade (comprimida al rango de la pantalla) y cuánto de lo que hay detrás la atraviesa, blanco para todo, negro para nada. |

Las vistas propias de un paquete de shaders aparecen después de estas, con sus nombres. La vista no
se guarda, así que vuelve a estar desactivada la próxima vez que abras el juego.
