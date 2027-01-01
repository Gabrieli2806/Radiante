[← Ajustes](../opciones.md) · [Índice](../README.md)

# Calidad

![Ajustes de Radiante: Calidad](../../images/ui/settings-quality.png)

| Control | Rango / Valores | Por defecto | Qué hace |
|---|---|---|---|
| **Trazado de Rayos** | Activado / Desactivado | Activado | Cambia al instante entre el renderizador con trazado de rayos de Radiante y el de Minecraft, igual que la tecla Alternar Trazado de Rayos (sin asignar por defecto; se asigna en Controles). El mundo se reconstruye para el renderizador que toma el relevo. Aparece dentro de un mundo. |
| **Nivel de calidad** | Baja · Media · Alta · Ultra · Personalizado | — | Ajusta de una vez lo que más cuesta. Ver [Calidad y rendimiento](../calidad-y-rendimiento.md). |
| **Ajuste automático** | Iniciar | | Mide tu tarjeta gráfica (en los menús se guía por el modelo) y elige para ella el escalador, el nivel de calidad, la distancia de renderizado y el detalle de texturas. Nada cambia hasta que pulsas Aplicar. |
| **Luz a Resolución Completa** | Activado / Desactivado | Desactivado | Avanzado. Calcula la luz suave en cada píxel y no en uno de cada cuatro: sombras más finas en las esquinas y bajo las hojas, menos FPS. Siempre activada con Reconstrucción de Rayos, y entonces en gris. |
| **Rayos de Luz Suave** | 1 – 2 | 1 | Avanzado. Rayos que buscan luz suave en cada punto. Con 2 se ve más limpio en movimiento, y va más lento. |
| **Actualizaciones de Luz** | 4 – 128 | 32 | Avanzado. Cuántos miles de caras de bloques recalculan su luz en cada fotograma. Más alto sigue antes a una puerta, una lámpara o el sol. |
| **Reflejos entre Espejos** | 0 – 8 | 3; 0 en un teléfono | Avanzado. Por cuántos espejos más sigue un reflejo cuando uno mira a otro, como en una sala de hierro u oro. Con 0, un espejo dentro de otro se pinta de su propio color. Solo cuesta donde hay espejos enfrentados. |
| **Sombras Nítidas en Reflejos** | Activado / Desactivado | Activado | Avanzado. Traza las sombras del sol en espejos y agua. Desactivado es más rápido, y esas sombras se ven a bloques. |
| **Escalador** | DLSS · Nativo · FSR · XeSS. Solo los que funcionan en tu equipo | DLSS si el controlador de NVIDIA lo trae; si no, FSR (XeSS en Intel, si lo has añadido) | Lo que amplía la imagen. Ver abajo y [Escaladores](../escaladores.md). |
| **Modo DLSS** | Rendimiento Ultra · Rendimiento · Equilibrado · Calidad · DLAA · Personalizado | Rendimiento Ultra | Solo con DLSS. La resolución a la que DLSS renderiza antes de escalar. Personalizado muestra Resolución de Render. |
| **Reconstrucción de Rayos** | Activado / Desactivado | Activado | Avanzado. Solo con DLSS. El denoiser propio de DLSS; desactivado, Radiante limpia la luz él mismo y DLSS solo escala, lo que puede ayudar contra el ghosting. Solo aparece donde se pueden usar los dos: el DLSS del controlador solo tiene Reconstrucción de Rayos ([un DLSS más nuevo](../escaladores.md#avanzado-un-dlss-más-nuevo)). |
| **Modo de Escalado** | FSR: Rendimiento Ultra · Rendimiento · Equilibrado · Calidad · AA Nativo. XeSS añade Ultra Calidad y Ultra Calidad Plus. Los dos terminan con Personalizado | Rendimiento Ultra | Lo mismo que Modo DLSS, para FSR y XeSS. El nivel de Calidad también lo ajusta. |
| **Resolución de Render** | 20% – 100% con DLSS, 33% – 100% con FSR y XeSS | 50% | Solo en el modo **Personalizado**: qué parte de la resolución de pantalla se traza antes de que el escalador la amplíe. Menos es más rápido y más suave. Elegir un nivel de Calidad u otro modo lo deja. |
| **Resolución Automática** | No · 30 – 240 FPS | No | Baja la resolución de render mientras la GPU no llega a estos fotogramas por segundo y la sube cuando puede, de un fotograma a otro y sin parar el juego. Nunca pasa de la resolución de tu modo, así que necesita uno con margen por debajo: con DLSS, Calidad, Equilibrado o Personalizado; con FSR y XeSS, cualquiera menos Rendimiento Ultra. Se guía por la GPU: un procesador lento o un límite de fotogramas no la bajan. Con Generación de Fotogramas cuenta los de antes de ella. No actúa en el Modo Foto, en VR ni con paquetes de shaders que no estén preparados. |
| **Resolución Automática Mínima** (avanzado) | 50% – 95% | 65% | Hasta dónde puede bajar, como parte de la resolución de tu modo. DLSS no baja de la mitad de la pantalla. |
| **Resolución de Salida** | Nativa · 1440p · 1080p · 900p · 720p · Personalizada (solo salen los tamaños menores que la ventana) | Nativa; en un teléfono, Automática, que dibuja los mismos píxeles plegado o abierto | El tamaño al que se renderiza y escala el mundo antes de que un escalado final (FSR 1; en un teléfono, Snapdragon GSR 1) llene la ventana. El HUD y el texto siguen nítidos. En una pantalla 4K es donde más se ahorra. |
| **Escala de Salida** | 25% – 99% | 75% | Solo con Resolución de Salida en Personalizada: qué parte del tamaño de la ventana se renderiza. Muestra el tamaño que resulta. |
| **Tipo de Generación de Fotogramas** | Auto · DLSS · FSR | Auto | Aparece donde la GPU soporta ambos. Auto elige DLSS si la GPU lo soporta, FSR si no. FSR funciona con cualquier escalador pero solo duplica. |
| **Generación de Fotogramas** | Apagado · 2x … 4x | Apagado | Fotogramas extra entre los renderizados. 2x con FSR; la de DLSS, y más de 2x en RTX 50, con [los archivos de NVIDIA](../escaladores.md#avanzado-un-dlss-más-nuevo). Ver [Generación de fotogramas](../escaladores.md#generación-de-fotogramas). |
| **NVIDIA Reflex** | Desactivado / Activado / Activado + Boost | Desactivado | Baja latencia; Activado + Boost además mantiene altos los relojes de la GPU (más consumo). Solo NVIDIA con `VK_NV_low_latency2`; oculto en otras GPUs. Sin reinicio. |

## Los escaladores

Radiante limpia su propia luz, así que un escalador solo tiene que ampliar la imagen. DLSS puede encargarse también de la
limpieza.

- **DLSS**: con Reconstrucción de Rayos activada, DLSS limpia y amplía a la vez, el de menos ruido y reflejos más finos;
  desactivada, solo amplía. NVIDIA RTX, con el DLSS del controlador gráfico.
- **FSR**: FSR 3. Cualquier GPU, viene incluido. Es el valor por defecto donde no hay DLSS.
- **XeSS**: Windows, recomendado en Intel Arc. Su archivo lo añades tú: [Añadir XeSS](../escaladores.md#añadir-xess).
- **Nativo**: sin escalador, a resolución nativa. Cualquier GPU; el más caro.
