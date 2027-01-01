[← Volver al índice](README.md)

# Radiante en Android (experimental)

![Minecraft en un teléfono, con trazado de rayos: una montaña y un lago al atardecer, con el cielo reflejado en el agua](../images/android/coast-sunset.webp)

Radiante también funciona en teléfonos Android que trazan rayos por hardware. Es el mismo Minecraft Java y el mismo mod que en un
ordenador, con luz, sombras y reflejos trazados de verdad. **Todas las imágenes de esta página se tomaron en un teléfono**, un
Galaxy Z Fold 7.

> [!WARNING]
> Es experimental. Solo se ha jugado en dos teléfonos, los calienta bastante, y puede que no arranque en el tuyo.

## Qué necesitas

| | |
|---|---|
| Un teléfono con trazado de rayos por hardware | Un Samsung Galaxy S23 o posterior, o uno con un chip equivalente: un Snapdragon 8 Gen 2, Dimensity 9200 o Exynos 2200, o posterior. Su driver de Vulkan necesita ray queries (`VK_KHR_ray_query`) |
| Un launcher de Minecraft Java | Uno que ejecute esta versión de Minecraft con Java 25 sobre el **driver de Vulkan del propio teléfono**. Uno que pase por OpenGL no sirve |
| El jar de Fabric | El mismo que en un ordenador. El renderizador para teléfonos va dentro |

### Teléfonos probados

Estos dos. Los demás con un chip así deberían funcionar, pero nadie los ha probado todavía.

| Teléfono | Chip | Resultado |
|---|---|---|
| Galaxy Z Fold 7 | Snapdragon 8 Elite (Adreno 830) | Funciona, cerrado y abierto. De ahí salen las imágenes |
| Galaxy S23 Ultra | Snapdragon 8 Gen 2 (Adreno 740) | Funciona desde la versión siguiente a la 1.5.0, a unos 30 FPS, según un jugador. Su driver rechaza los shaders de la 1.4.0 |

¿Has probado otro? Cuéntanoslo en [Discord](https://discord.gg/DhBbAzugZ9), con tu `latest.log`.

> [!NOTE]
> Hasta la 1.4.0, los launchers que guardan el juego en el almacenamiento compartido del teléfono, como Zalith Launcher, dicen
> `renderer not loaded`: Android solo deja que una app cargue código desde su propia carpeta. La 1.5.0 lo resuelve.

## Instalación

1. En tu launcher, crea una instancia con Fabric para una versión de Minecraft que tenga Radiante.
2. Pon Fabric API y el jar de Radiante de esa versión en su carpeta `mods`.
3. En los ajustes del launcher, elige el driver de Vulkan del propio teléfono.
4. Abre el juego. La primera vez tarda más: los shaders se compilan para tu teléfono, y un aviso muestra el progreso.
5. Entra en un mundo. Radiante ya está activado.

## Cómo se ve

La luz es la misma que en un ordenador: el sol y sus sombras, las lámparas, los reflejos en el agua, la lluvia, la lava y la niebla.

![Una ladera verde por la mañana, con sombras largas y el humo de una fogata](../images/android/hills-morning.webp)

![El sol sobre el mar, reflejado en el agua](../images/android/sea-noon.webp)

![Una antorcha que ilumina la hierba de noche](../images/android/torch-night.webp)

![Lluvia sobre un valle](../images/android/rain.webp)

![El Nether, iluminado por la lava y la piedra luminosa](../images/android/nether.webp)

En un teléfono que se abre, se adapta a la pantalla y dibuja el mismo número de píxeles, así que va más o menos igual de rápido:

![La costa al atardecer en la pantalla abierta del teléfono, casi cuadrada](../images/android/unfolded-sunset.webp)

## El menú, con el dedo

Los ajustes son los del ordenador, con filas, flechas y deslizadores más grandes. Arrastra para desplazarte y **mantén
pulsado** un ajuste para leer qué hace sin cambiarlo. Si usas ratón o mando, desactiva **Menú Táctil** en
[Otros](opciones/otros-y-depuracion.md).

![Ajustes de Radiante en un teléfono: la sección Calidad, con GSR 2 como escalador](../images/android/menu-quality.webp)

![Ajustes de Radiante en un teléfono: la sección Otros, con el menú táctil activado](../images/android/menu-other.webp)

## Velocidad y calor

Un teléfono solo va a toda velocidad mientras está fresco. En el Fold 7, con los ajustes con los que empieza y a batería:

| El teléfono está | Fotogramas por segundo |
|---|---|
| Fresco o templado | 30 o más, hasta 60 |
| Caliente al tacto, tras jugar mucho rato | Entre 14 y 29 |

**[Mantener Fresco el Teléfono](opciones/rendimiento.md)** viene activado. Busca 60 fotogramas por segundo, baja a 30 cuando el
teléfono frena su GPU y después dibuja una imagen más pequeña, para que puedas seguir jugando.

Para ganar fotogramas:

- No juegues mientras carga: se calienta mucho antes.
- Quítale la funda si es gruesa.
- Deja baja la distancia de renderizado. Empieza en 6 chunks.
- Baja el **Nivel de calidad** o la **Resolución de Salida**.

## En qué se diferencia de un ordenador

- El trazador de rayos es el mismo, Radiante Flux, con menos rayos para empezar.
- La imagen se amplía con **Snapdragon GSR 2**, sea cual sea la marca del teléfono. No hay DLSS, FSR 3, XeSS, generación de
  fotogramas ni HDR.
- Empieza ligero. Se puede elegir cualquier ajuste, y los que pesan demasiado para un teléfono lo dicen.
- Hay más grano que en un ordenador, sobre todo en interiores y mientras te mueves.
- Los paquetes de shaders hechos sobre Radiante funcionan. Uno con un pipeline propio no, salvo que su autor lo haya hecho para
  teléfonos.

## Si no funciona

| Qué ves | Qué significa |
|---|---|
| `renderer not loaded` | El launcher guarda el juego en el almacenamiento compartido (mira arriba). Actualiza a la 1.5.0 o usa un launcher que lo guarde en su propia carpeta |
| `the pipeline could not be built` | El driver del teléfono rechazó los shaders. Envía tu `latest.log`: dice cuál y por qué |
| Los gráficos normales de Minecraft | El teléfono o el driver del launcher no tiene ray queries. Las líneas con `[Support]` del log dicen qué falta |
| `trazado de rayos apagado en este dispositivo` | El driver del teléfono cerró el juego dos veces mientras preparaba los shaders, así que Radiante deja el trazado apagado. Mándanos el texto de esa pantalla |
| El juego se cierra solo | Suele ser la memoria: cierra otras apps y baja la distancia de renderizado |

El log es `logs/latest.log`, en la carpeta de la instancia. Cómo está hecho el renderizador del teléfono se explica en la
[documentación para desarrolladores](../dev/android.md), en inglés.
