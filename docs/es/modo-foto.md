[← Volver al índice](README.md)

# Modo foto

El modo foto congela el mundo, libera la cámara y promedia un fotograma tras otro de la imagen trazada a través de una lente delgada física trazada desde la cámara. Con el **Denoiser** activado (por defecto) promedia la imagen ya limpia y queda sin ruido en unas decenas de muestras; desactivado, promedia el trazado de rayos tal cual, una imagen de referencia sin denoiser que necesita miles de muestras para que desaparezca el ruido.

## Cómo abrir el modo foto

El modo foto no tiene tecla hasta que le asignes una: en **Opciones → Controles → Asignación de teclas** de Minecraft, bajo **Radiante**, asigna **Modo foto** y pulsa esa tecla dentro de un mundo.

> [!TIP]
> Entra al modo foto desde primera persona para una cámara limpia sin tu personaje, o cambia antes a tercera persona (`F5`) si quieres que tu personaje quede posando en el mundo mientras vuelas con la cámara a su alrededor.

## El mundo se queda quieto

Todo se detiene al abrir el modo foto: mobs, jugadores, objetos, partículas, agua, fuego y el cielo. Nada se mueve mientras la imagen acumula sus muestras, así que nada sale borroso.

Para esperar el momento justo, pulsa `F` o haz clic en **Mundo**, en la barra de abajo: el mundo sigue mientras encuadras y la vista es en vivo. Pulsa `F` otra vez en el instante que quieras. Guardar también lo congela.

> [!IMPORTANT]
> En un servidor, y en un mundo abierto a LAN, solo tú ves el mundo detenido. Los demás siguen jugando y **tu personaje sigue ahí**: te pueden atacar mientras haces la foto. El modo foto lo avisa al abrirse, y recibir daño lo cierra. En un mundo de un jugador el juego está en pausa y no te puede pasar nada.

Lo que pasa mientras tanto en el servidor te llega al salir del modo foto o al soltar el mundo: los mobs y los jugadores aparecen entonces donde están de verdad. Un personaje congelado en el aire baja al suelo en el servidor, aunque la foto lo conserva en el aire. Si el mundo se queda congelado mucho tiempo en un servidor con mucha gente, se suelta solo.

## Controles

| Entrada | Acción |
|---|---|
| `WASD` / `Espacio` / `Shift` | Volar con la cámara del modo foto (mantén `Ctrl` para ir más rápido) |
| Rueda del ratón (en la escena) | Ajustar la velocidad de vuelo (`Shift` + rueda ajusta el campo de visión) |
| Mantener un botón del ratón (en la escena) | Orientar la cámara; el cursor queda sujeto mientras gira, como al jugar |
| Clic izquierdo (en la escena) | Enfocar la lente en el bloque o entidad bajo el cursor |
| `H` o `F1` | Ocultar o mostrar la interfaz del modo foto |
| `F2` | Guardar la foto, en el formato elegido en Calidad |
| `F` | Congelar el mundo o dejar que siga |
| `Tab` | Pasar a la siguiente pestaña del panel |
| `R` | Restablecer posición, lente y exposición |
| `Esc` | Salir del modo foto y volver al juego normal |

## El panel

Un solo panel a la derecha, con una pestaña para cada paso (`Tab` pasa a la siguiente). Muestra solo los controles que hacen algo en ese momento, y mientras arrastras uno se esconde el resto para que veas la imagen. Doble clic o clic derecho en un control deslizante lo devuelve a su valor, y la rueda lo mueve poco a poco.

### Cámara

![La pestaña Cámara del modo foto: aspectos, lente, desenfoque y enfoque sobre un lago](../images/ui/photo-camera.png)

- **Estilos**: Natural, Paisaje, Retrato, Macro, Cinemático, Nocturno y Dramático. Cada uno pone a la vez el zoom, el desenfoque y la exposición, y enfoca lo que está en el centro. **Restablecer** (`R`) vuelve a la cámara de partida.
- **Lente** y **Campo de visión**: el zoom, por objetivos de cámara (14 a 135 mm) o en grados.
- **Inclinación** y **Exposición**.
- **Desenfoque**: cuánto se abre la lente. En `No` todo sale nítido. Es una lente trazada de verdad, también a través de cristal, agua y reflejos.
- **Enfoque**: la distancia a lo que sale nítido. Lo más fácil es hacer clic en la imagen sobre lo que quieras enfocar.
- **Forma del Bokeh**: la de las luces desenfocadas, redonda o de 5 a 8 lados, con su giro.

> [!TIP]
> Mientras mueves la cámara la vista va sin desenfoque, para que se vea limpia; el desenfoque entra en cuanto te quedas quieto. Los demás cambios se funden con la imagen que había en vez de empezar de cero.

### Escena

![La pestaña Escena del modo foto: escenas preparadas, hora y tiempo](../images/ui/photo-scene.png)

Escenas preparadas (Amanecer, Mañana, Mediodía, Hora Dorada, Atardecer, Hora Azul, Luz de Luna, Día Lluvioso, Tormenta y Noche de Tormenta), y la **Hora del día** y el **Clima** por separado. Solo los ves tú, en un servidor igual que en tu mundo, y terminan con el Modo Foto. **La del mundo** vuelve a los del mundo.

### Marco

![La pestaña Marco del modo foto: formatos, guías, logo y manos](../images/ui/photo-frame.png)

El formato al que se recorta la foto (la pantalla, `16:9`, `2.39:1`, `1.85:1`, `4:3`, `1:1` o `9:16`), las **Guías** para componer, que nunca salen en la foto, el **Logo** de Radiante en una esquina del PNG y las **Manos**.

### Calidad

![La pestaña Calidad del modo foto: cuánto acumula, el denoiser y el archivo](../images/ui/photo-save.png)

- **Rápida / Buena / Alta / Máxima**: cuántos fotogramas se promedian (64, 256, 1024 o 4096). Buena sale limpia en casi cualquier escena.
- **Resolución**: **Completa al guardar** (por defecto) encuadra a la resolución del juego y traza la foto en cada píxel de la pantalla, con más detalle; le basta con la cuarta parte de fotogramas. **Como al jugar** es más rápida y **Completa** lo hace siempre. Si no hay memoria de vídeo suficiente, la foto se guarda como al jugar.
- **Denoiser**: activado, cada fotograma se limpia y luego se promedia. Desactivado, se promedian los rayos tal cual: una imagen de referencia que necesita la calidad Máxima y minutos.
- **Formato**: PNG, EXR (luz HDR lineal en coma flotante de 16 bits, para Blender, Darktable, DaVinci Resolve o Photoshop) o los dos.

## Guardar

**Guardar foto** (`F2`), en la barra de abajo, guarda la foto en la carpeta `screenshots/` cuando termina de revelarse; la barra dice cuánto falta, y el mismo botón la **cancela**. Mientras tanto la cámara y los controles no se mueven. Los archivos se llaman `radiante_photo_<fecha>_<hora>.png` / `.exr`.
