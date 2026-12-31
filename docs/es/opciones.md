[← Volver al índice](README.md)

# Ajustes

Se abren con `F6` dentro de un mundo, o desde Opciones → Ajustes de vídeo → Radiante (también en el menú principal).

![Ajustes de Radiante: Calidad](../images/ui/settings-quality.png)

## Cómo funciona la pantalla

- **Las secciones** están a la izquierda. Deja el ratón sobre un ajuste para leer qué hace: en el panel de la
  derecha, o debajo del ajuste si en la ventana no cabe el panel.
- **Cambiar un ajuste:** haz clic en un interruptor; haz clic en cualquiera de las flechas junto a un valor para ir
  atrás o adelante en su lista (el clic derecho también va atrás); arrastra la barra de un deslizador o haz clic en
  ella.
- **Volver al valor por defecto:** un ajuste que no está en su valor por defecto muestra bajo el ratón una flecha
  pequeña junto al valor; haz clic en ella o pulsa **Supr**. La descripción dice cuál es.
- **Aplicar** aplica los cambios y deja la pantalla abierta; cuenta los que faltan por aplicar, que llevan una marca
  ámbar a la izquierda. **Hecho** aplica y cierra; **Deshacer** descarta lo cambiado desde el último Aplicar. Los
  cambios se compilan en segundo plano con un aviso de progreso arriba a la
  derecha.
- **Antes / Después** (el icono del marco partido arriba, dentro de un mundo con trazado activo, o con su propia
  tecla en Controles, sin asignar) aplica los cambios, oculta los paneles y las manos y divide la pantalla: a la
  izquierda el juego sin Radiante (**RADIANTE NO**, tomado al abrir la comparación: el trazado se apaga dos segundos
  mientras se toma), a la derecha el mundo trazado en vivo, con el nombre de su shader pack. Pulsa cualquiera de las
  dos etiquetas para elegir qué muestra: la izquierda, Radiante apagado o un shader pack con el que tomar la imagen
  (el pack se pone, se fotografía y se quita), y la derecha, el shader pack de la imagen en vivo, que queda elegido.
  El divisor se arrastra, se mueve con la rueda o con Izquierda / Derecha (Inicio / Fin para los bordes), el icono del
  marco partido de arriba lo centra y manteniendo **Espacio** se ve el lado izquierdo en toda la pantalla. **Esc** o
  el icono de la flecha vuelve.

  ![Antes / Después: la mitad izquierda es Minecraft sin Radiante y la derecha está trazada](../images/ui/before-after.png)

- **Buscar** encuentra un ajuste en cualquier sección, también los avanzados: por su nombre, o por su descripción si
  ningún nombre lleva esas palabras. No importan las mayúsculas ni los acentos.
- **Avanzado** (abajo) muestra los controles finos de cada sección en grupos plegables, y añade la sección
  Depuración. Desactivado, no se muestran los ajustes que ahora mismo no hacen nada (Sombras de Nubes sin nubes
  volumétricas).
- **Restablecer valores** (abajo a la izquierda) devuelve todo a una instalación nueva. Mantén **Ctrl** para
  convertirlo en **Recompilar Shaders**, por si la imagen se ve mal tras un cambio.
- **Salida HDR** se aplica tras reiniciar. Al salir de la pantalla se listan los cambios
  pendientes.

El panel también muestra el **impacto en el rendimiento** de cada ajuste (Ninguno, Bajo, Medio, Alto o Variable), por
qué una fila en gris no hace nada ahora mismo, y qué otros ajustes reemplaza.

## Secciones

| Sección | Qué contiene |
|---|---|
| [Calidad](opciones/calidad-y-escalado.md) | Trazado de rayos sí/no, nivel de calidad, ajuste automático, escalador, resolución, generación de fotogramas, Reflex |
| [Imagen](opciones/imagen.md) | Estilo de imagen, mapeo de tonos, exposición, nitidez, HDR, desenfoque de movimiento, profundidad de campo |
| [Iluminación](opciones/iluminacion.md) | Brillos, translucidez, muestreo de luces de bloque, luz en la mano, alcance de luz de entidades |
| [Cielo y Agua](opciones/cielo-niebla-agua.md) | Atmósfera, trayectoria del sol, estrellas, nubes, niebla, agua |
| [Extras](opciones/extras.md) | Lo que Radiante añade aparte del trazado de rayos: suelo mojado, charcos, nieve, viento, ambiente de bioma, espuma y ondas del agua, vidrio sin bordes, luz en la mano |
| [Rendimiento](opciones/rendimiento.md) | Espejos, parallax, detalle de texturas, construcción de chunks |
| [Otros y Depuración](opciones/otros-y-depuracion.md) | Contorno de bloque, overlays de otros mods; vistas de depuración y logs (Avanzado) |
| [Referencia avanzada](opciones/referencia-avanzada.md) | Los ajustes finos que solo aparecen con **Avanzado** activado, con rangos y valores por defecto |
| *El nombre de un paquete de shaders* | Los ajustes propios de ese paquete, cuando se usa uno que no es Radiante Flux |
| Complementos | Opciones de mods hechos sobre Radiante ([API](api.md#radianteaddons)) |

Un ajuste solo aparece cuando el pipeline, la GPU o el paquete de shaders lo soportan: Modo DLSS solo con DLSS,
Reflex solo en NVIDIA, generación de fotogramas no con HDR. Si algo de aquí no está en tu pantalla, es por eso.

## Presets

**Presets**, junto a la búsqueda, guarda tus aspectos. **Guardar Actual** añade el que tiene el juego ahora y te deja
escribir su nombre; **Importar Código** añade uno cuyo código copiaste. Elige un preset para ver qué ajustes
cambiaría, y luego:

- **Aplicar** (o un segundo clic) cambia a él.
- **Copiar Código** lo copia como texto, para enviárselo a alguien.
- **Sobrescribir** lo reemplaza por el aspecto que tiene el juego ahora, con el mismo nombre, tras un segundo clic.

Un preset guarda luz, cielo, agua, extras, tono y efectos de cámara; el escalador, la generación de fotogramas y el
HDR se quedan como están. Dice con qué paquete de shaders se hizo cuando no es el que usas.

![La pantalla Presets](../images/ui/presets.png)

## Paquetes de shaders

![La pantalla Paquetes de shaders](../images/ui/shader-packs.png)

**Paquetes de shaders**, junto a Presets, elige cómo se dibuja el mundo:

- **Radiante Flux** (por defecto): el aspecto de Bedrock RTX.
- **Pixelated Lighting** (incluido): sombras y reflejos en los píxeles de la textura.
- Los que añadas: suelta el `.zip` en esta pantalla o ponlo en `radiante/shaderpacks/` (**Abrir carpeta**), como `.zip` o como carpeta. Es la carpeta
  propia de Radiante, no la carpeta `shaderpacks/` que usan Iris y OptiFine.

Radiante se queda apagado mientras Sodium esté instalado, y por tanto también con Iris, que lo necesita: mira las
[preguntas](preguntas-frecuentes.md#puedo-usarlo-con-sodium-iris-u-optifine).

Selecciona un paquete y pulsa **Usar**. Si no carga o no compila, Radiante vuelve a Radiante Flux y muestra el error
(**Copiar error** para el autor del paquete). Cada paquete guarda sus propios ajustes, y un paquete que no sea
Radiante Flux añade una sección con su nombre, con sus presets y ajustes. **Ajustes**, en el paquete en uso,
la abre.

Un paquete hecho para Radiante PT, el trazador que Radiante tuvo hasta la 1.5.0, lo dice en esta pantalla: si solo lo es una
parte, el resto se sigue dibujando; si lo es entero, no se puede usar.

![La sección propia de un paquete de shaders en los ajustes: la de Aether](../images/ui/pack-settings.png)

Para hacer el tuyo: [Crear un paquete de shaders](paquetes-de-shaders.md).

## Teclado y mando

| Teclado | Mando (Controlify) | Hace |
|---|---|---|
| Arriba / Abajo | Cruceta, stick izquierdo | Recorrer ajustes y botones |
| Izquierda / Derecha (Shift: ×10) | Stick derecho izquierda / derecha (×10) | Mover un slider, cambiar una lista |
| Enter / Espacio | A | Activar, pulsar, plegar un grupo |
| Supr | | Devuelve el ajuste a su valor por defecto |
| Tab / Shift+Tab | RB / LB | Sección siguiente / anterior |
| | B | Salir, como **Listo** |
| | X / Y | Aplicar / Deshacer |
