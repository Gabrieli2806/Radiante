[← Volver al índice](README.md)

# HDR

En una pantalla HDR, la luz del sol, la lava, las lámparas y los reflejos brillan más que el blanco en vez de
quedarse en un blanco plano.

## Activarlo

1. Activa HDR en Windows: Configuración → Sistema → Pantalla → HDR, para tu monitor. Que el monitor soporte HDR no
   basta: Windows tiene que estar usándolo. En Linux, actívalo en los ajustes de pantalla de un escritorio con HDR, como
   GNOME; ahí todavía no se ha probado.
2. En Radiante, activa **Salida HDR** (sección Imagen).
3. Pulsa **Aplicar**: la ventana pasa a HDR al momento. Si el ajuste dice que está activado pero no funciona, el HDR
   está apagado en Windows para la pantalla donde está el juego.

| Control | Rango | Por defecto | Se aplica |
|---|---|---|---|
| Salida HDR | Sí / No | No | Al aplicar |
| Brillo Máximo HDR | 200 – 4000 nits | 1000 | Al aplicar |
| Blanco de Papel HDR | 80 – 400 nits | 200 | Al aplicar |

- **Brillo Máximo:** lo más brillante que puede mostrar tu pantalla. Usa la especificación del monitor o la
  Calibración HDR de Windows. El sol y la lava de cerca se ajustan por debajo.
- **Blanco de Papel:** qué tan brillantes se ven los menús, el texto y las superficies normales. En la práctica, el
  brillo general: súbelo en una habitación con luz, bájalo a oscuras. Para ver el juego igual de brillante que con
  la Salida HDR apagada, iguálalo al **brillo del contenido SDR** de Windows (Configuración → Sistema → Pantalla →
  HDR): su barra en N son 80 + 4 × N nits, así que 40 son 240.

> [!NOTE]
> La generación de fotogramas no está disponible con Salida HDR activada.

La ventana usa scRGB, o HDR10 donde el sistema solo ofrece ese. La pantalla F3 dice cuál.

## Calibrar HDR

**Calibrar HDR**, bajo Salida HDR cuando HDR ya funciona, ajusta los mismos dos valores con imágenes en vez de
números:

1. Baja el máximo hasta que se vean las marcas del cuadrado y luego súbelo hasta que apenas desaparezcan.
2. Elige el blanco de papel sobre dos imágenes del juego: en la oscura deben distinguirse apenas los árboles del fondo, y
   en la clara el hielo no debe verse lavado.
3. Revisa el resultado: el sol está justo en el máximo que elegiste. Si su centro más pálido y las nubes finas que lo
   cruzan se pierden en un blanco liso, el máximo es mayor de lo que da tu pantalla: vuelve atrás y bájalo. Luego **Listo**
   y **Aplicar**.

![Calibración HDR: elegir el blanco de papel y revisar el resultado](../images/ui/hdr-calibration.png)

## Comprobar que HDR funciona de verdad

**Vista de Depuración HDR** (sección Depuración, con Avanzado activado) tiñe de azul todo lo que se muestra en rango
SDR. Lo que conserva su color se está mostrando en HDR real. No se guarda y se apaga al siguiente arranque.

<!-- Captura pendiente: la misma escena con una luz intensa, HDR activado y desactivado. Una foto de la pantalla capta la diferencia mejor que un PNG, que se ve en SDR. -->
