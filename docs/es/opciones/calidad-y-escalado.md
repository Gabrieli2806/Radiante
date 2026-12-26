[← Ajustes](../opciones.md) · [Índice](../README.md)

# Calidad

![Ajustes de Radiante: Calidad](../../images/ui/settings-quality.png)

| Control | Valores | Por defecto | Qué hace |
|---|---|---|---|
| **Trazado de Rayos** | Activado / Desactivado | Activado | Cambia al instante entre el renderizador con trazado de rayos de Radiante y el de Minecraft, igual que la tecla Alternar Trazado de Rayos (sin asignar por defecto; se asigna en Controles). El mundo se reconstruye para el renderizador que toma el relevo. Aparece dentro de un mundo. |
| **Nivel de calidad** | Baja · Media · Alta · Ultra · Personalizado | — | Ajusta de una vez lo que más cuesta. Ver [Calidad y rendimiento](../calidad-y-rendimiento.md). |
| **Ajuste automático** | Iniciar | | Mide tu tarjeta gráfica (en los menús se guía por el modelo) y elige para ella el escalador, el nivel de calidad, la distancia de renderizado y el detalle de texturas. Nada cambia hasta que pulsas Aplicar. |
| **Escalador** | DLSS · Nativo · FSR · XeSS. Los no instalados salen como `(Instalar)` o `(Requiere reinicio)` | DLSS si está instalado y la GPU lo soporta; si no, XeSS si está instalado, y si no FSR | Lo que amplía la imagen, y el denoiser que va con él. Ver abajo y [Escaladores](../escaladores.md). |
| **Versión de DLSS** | Controlador · Más nueva | Controlador; Más nueva si DLSS se había descargado | Solo con DLSS, y solo si el controlador gráfico trae el suyo. La más nueva se descarga de NVIDIA. Se usa desde el próximo inicio. Ver [Instalar DLSS](../escaladores.md#instalar-dlss-o-xess). |
| **Modo DLSS** | Rendimiento Ultra · Rendimiento · Equilibrado · Calidad · DLAA · Personalizado | Rendimiento Ultra | Solo con DLSS. La resolución a la que DLSS renderiza antes de escalar. Personalizado muestra Resolución de Render. |
| **Reconstrucción de Rayos** | Activado / Desactivado | Activado | Avanzado. Solo con DLSS. El denoiser propio de DLSS; desactivado, NRD hace el denoising y DLSS solo escala, lo que puede ayudar contra el ghosting. Solo aparece donde la GPU puede usar ambos. |
| **Modo de Escalado** | FSR: Rendimiento Ultra · Rendimiento · Equilibrado · Calidad · AA Nativo. XeSS añade Ultra Calidad y Ultra Calidad Plus. Los dos terminan con Personalizado | Rendimiento Ultra | Lo mismo que Modo DLSS, para FSR y XeSS. El nivel de Calidad también lo ajusta. |
| **Resolución de Render** | 20% – 100% con DLSS, 33% – 100% con FSR y XeSS | 50% | Solo en el modo **Personalizado**: qué parte de la resolución de pantalla se traza antes de que el escalador la amplíe. Menos es más rápido y más suave. Elegir un nivel de Calidad u otro modo lo deja. |
| **Resolución de Salida** | Nativa · 1440p · 1080p · 900p · 720p · Personalizada (solo salen los tamaños menores que la ventana) | Nativa; en un teléfono, Automática, que dibuja los mismos píxeles plegado o abierto | El tamaño al que se renderiza y escala el mundo antes de que un escalado final (FSR 1; en un teléfono, Snapdragon GSR 1) llene la ventana. El HUD y el texto siguen nítidos. En una pantalla 4K es donde más se ahorra. |
| **Escala de Salida** | 25% – 99% | 75% | Solo con Resolución de Salida en Personalizada: qué parte del tamaño de la ventana se renderiza. Muestra el tamaño que resulta. |
| **Tipo de Generación de Fotogramas** | Auto · DLSS · FSR | Auto | Aparece donde la GPU soporta ambos. Auto elige DLSS si la GPU lo soporta, FSR si no. FSR funciona con cualquier escalador pero solo duplica. |
| **Generación de Fotogramas** | Apagado · 2x … 4x | Apagado | Fotogramas extra entre los renderizados. Oculto con Salida HDR. Ver [Generación de fotogramas](../escaladores.md#generación-de-fotogramas). |
| **NVIDIA Reflex** | Desactivado / Activado / Activado + Boost | Desactivado | Baja latencia; Activado + Boost además mantiene altos los relojes de la GPU (más consumo). Solo NVIDIA con `VK_NV_low_latency2`; oculto en otras GPUs. Sin reinicio. |

## Los escaladores

- **DLSS**: con Reconstrucción de Rayos activada, DLSS hace denoising y escalado a la vez, el de
  menos ruido; desactivada, NRD hace el denoising y DLSS escala. Solo NVIDIA, del controlador gráfico
  o descargado en el juego.
- **FSR**: denoiser NRD (RELAX) y FSR 3. Cualquier GPU, viene incluido. Es el valor por
  defecto si DLSS no está instalado.
- **XeSS**: NRD y XeSS. Windows, se descarga en el juego. Recomendado en Intel Arc.
- **Nativo**: NRD sin escalador, a resolución nativa. Cualquier GPU; el más caro.

## Elegir un escalador no instala nada solo

Elegir `DLSS (Instalar)` muestra **Instalar DLSS (115 MB)** debajo del selector. **Borrar DLSS** también está ahí,
con Avanzado activado. Una vez descargado se puede usar al momento. Ver [Escaladores](../escaladores.md).
