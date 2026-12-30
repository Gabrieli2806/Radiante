[← Volver al índice](README.md)

# Preguntas frecuentes

## ¿Qué tarjeta gráfica necesito?

Una con trazado de rayos por hardware: NVIDIA RTX 20 o posterior, AMD RX 6000 o posterior, o Intel Arc. AMD e Intel
funcionan, pero están menos probadas. Los detalles están en [Requisitos](primeros-pasos.md#requisitos).

## ¿Funciona en servidores?

Sí. Radiante solo cambia cómo dibuja tu juego, así que el servidor no necesita nada y nadie más nota la diferencia. Un
servidor que quiera verse mejor con Radiante tiene [su propia página](servidores.md).

## ¿Puedo usarlo con shaders de Iris, OptiFine o Sodium?

Los paquetes de shaders de Iris u OptiFine no funcionan en Radiante: tiene [los suyos propios](paquetes-de-shaders.md).
Mientras haya un paquete de Iris activado, Radiante se aparta y no traza.

## ¿Necesito un paquete de recursos?

No. Radiante trae sus propios mapas para 159 texturas vanilla. Los paquetes LabPBR y los de Bedrock RTX (`.mcpack`) añaden
más detalle: mira [Bedrock RTX](bedrock-rtx.md).

## ¿Radiante PT o Radiante Flux?

Son los dos trazadores. Flux da muchos más fotogramas por segundo con casi el mismo aspecto y funciona en cualquier GPU con
ray queries. La [comparación](opciones/calidad-y-escalado.md#los-trazadores) dice qué tiene cada uno.

## ¿Cómo consigo más FPS?

Baja el **Nivel de calidad** y luego usa un escalador en un modo más rápido. [Calidad y
rendimiento](calidad-y-rendimiento.md) dice qué cuesta más, y el **Ajuste automático** mide tu GPU y elige por ti.

## ¿Por qué se ve grano en la imagen?

Cada píxel traza pocos rayos y lo que limpia el ruido necesita unos fotogramas. Se nota más a oscuras y en movimiento. La
Reconstrucción de Rayos de DLSS es la que mejor limpia; con otros escaladores ayuda un modo más lento o el **Muestreo de Luz
de Bloques**.

## El primer inicio tarda mucho. ¿Es normal?

Sí. Los shaders se compilan una vez para tu tarjeta gráfica, en segundo plano, y otra vez cuando se actualiza Radiante o el
driver. Mientras tanto puedes usar los menús.

## ¿Funciona en Android?

De forma experimental, en teléfonos con trazado de rayos por hardware: mira
[Android](primeros-pasos.md#android-experimental).

## ¿Funciona en Mac?

No. macOS no tiene un driver de Vulkan con el trazado de rayos que Radiante necesita.

## ¿Es gratis?

Sí. El código es abierto, con licencia GPL-3.0, en [GitHub](https://github.com/Gabrieli2806/Radiante). Si quieres apoyarlo,
está [Ko-fi](https://ko-fi.com/gabrieli2806).

## Algo va mal. ¿Dónde pregunto?

Mira antes en [Solución de problemas](solucion-de-problemas.md). Después pregunta en
[Discord](https://discord.gg/DhBbAzugZ9) o abre un [issue](https://github.com/Gabrieli2806/Radiante/issues), con tu
`logs/latest.log`.
