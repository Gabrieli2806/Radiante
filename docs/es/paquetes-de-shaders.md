# Hacer un paquete de shaders

Idiomas: **ES** · [EN](../en/shader-packs.md)

Un paquete de shaders es el path tracer que usa Radiante: un zip con shaders GLSL y un `configs.json`. Radiante trae
Radiante PT y un paquete construido sobre él, Pixelated Lighting; los jugadores añaden otros en `radiante/shaderpacks/` y los eligen en **Paquetes de shaders** dentro de los
ajustes de Radiante ([opciones](opciones.md#paquetes-de-shaders)).

Esta página es para quien hace paquetes, tal como está hoy. El soporte de paquetes es nuevo: la interfaz sobre la que se
construyen todavía no está fijada, así que un paquete puede necesitar cambios tras una versión de Radiante. Lo planeado,
y cómo los paquetes seguirán funcionando entre versiones, está en el [diseño de los paquetes de shaders](../dev/shader-packs.md)
(en inglés).

## Empieza desde un ejemplo

Un paquete se construye sobre Radiante PT y solo contiene lo que cambia. Hay dos ejemplos en el repositorio,
[`examples/shaderpacks/`](../../examples/shaderpacks/): `radiante-example` (un gradeo de color, luz a través de las
hojas, tonos del agua y del cielo) e `inkwell` (aspecto de cómic: luz en bandas, colores de póster, contornos de
tinta). Un paquete también puede limitarse a dar otros valores por defecto a los ajustes de Radiante PT y corregir la
imagen, la forma más sencilla de hacer un aspecto propio. `pixelated-lighting`, que viene con Radiante como paquete incluido, cambia de dónde
salen los rayos de sombra y de reflejo (abajo).

1. Clona el repositorio y copia uno de ellos a una carpeta nueva a su lado.
2. En `configs.json`, dentro de `"radiante"`, cambia `display_name`, `version`, `author`, `license`, `description` e
   `icon` ([más](#la-ficha-y-la-página-de-tu-paquete)). Deja `"extends": "radiante-pt@1"`.
3. Cambia los archivos de hooks, añade ajustes, pases o shaders; quédate solo con los archivos que cambies.
4. `./gradlew shaderPackExamples` lo comprime en `build/shaderpacks/<carpeta>.zip`.
5. Copia el zip a `radiante/shaderpacks/` y elígelo en **Paquetes de shaders**.

## La ficha y la página de tu paquete

Lo que los jugadores ven de tu paquete en **Paquetes de shaders**: su nombre e imagen, botones para tus enlaces, la
descripción, una tabla pequeña y, debajo, una página tuya. Todo es opcional.

```json
"radiante": {
    "display_name": "My Pack",
    "version": "1.0.0",
    "authors": ["Ana", {"name": "Luis", "role": "Nubes"}],
    "credits": "Basado en Mellow, de TheCMK",
    "license": "MIT",
    "description": "Un aspecto suave para tardes largas.",
    "icon": "pack.png",
    "links": {
        "homepage": "https://modrinth.com/shader/my-pack",
        "discord": "https://discord.gg/example",
        "source": "https://github.com/me/my-pack",
        "issues": "https://github.com/me/my-pack/issues"
    },
    "extends": "radiante-pt@1",
    "api_version": 1,
    "requires": {"radiante": ">=1.2"}
}
```

| Campo | Se muestra como |
| --- | --- |
| `authors` | Nombres, cada uno un texto o `{"name", "role"}`. `author`, un solo texto, vale para uno |
| `credits` | En qué se basa el paquete y a quién agradecer |
| `license` | La licencia, con su nombre SPDX (`MIT`, `GPL-3.0`) |
| `links` | Un botón cada uno: `homepage`, `discord`, `source`, `issues`, `wiki` y `donate` tienen nombre en todos los idiomas; cualquier otra clave es el nombre del botón (`"Modrinth"`). Hasta 8 |
| `requires.radiante`, `api_version` | «Hecho para», y si funciona con el Radiante del jugador |

Los enlaces tienen que ser direcciones `https` simples, y Minecraft pregunta antes de abrir uno, con la dirección
completa. Un campo mal escrito se omite y el paquete carga igual: `/radiante pack validate` dice cuál.

### La página: `about.md`

Un archivo junto a `configs.json`, escrito en Markdown, como un README. Radiante lo muestra debajo de la ficha.

| Escribes | Sale |
| --- | --- |
| `# Título`, `## Sección`, `### Parte` | Títulos: grande, subrayado, en negrita |
| `**negrita**`, `*cursiva*`, `` `código` `` | **negrita**, *cursiva*, `código` |
| `- elemento`, `1. elemento` | Listas; dos espacios delante meten uno dentro del anterior |
| `> nota` | Una cita, con una barra a su lado |
| `\| a \| b \|` | Una tabla; la fila sobre `\| --- \| --- \|` es su cabecera |
| `[texto](https://...)` | Un enlace, que pregunta antes de abrirse |
| `![Lo que muestra](about/sky.png)` | Una imagen, en una línea propia |
| `---` | Una línea de lado a lado |
| Tres acentos graves antes y después | Un bloque de código |

El HTML no se lee, y sale tal como está escrito.

**Imágenes**

- Pocas: una arriba y una o dos más dicen lo suficiente. Van dentro del paquete, así que cada una lo hace más pesado de
  descargar para todos.
- **1920x1080 como máximo.** El panel mide unos cientos de píxeles de ancho en casi todas las pantallas, así que una más
  pequeña, de 960x540, ya se ve nítida ahí y ocupa la cuarta parte.
- Archivos PNG dentro del paquete, de 4 MB cada uno como máximo (y 2048 píxeles por lado). Una herramienta como
  [Squoosh](https://squoosh.app) u `oxipng` suele dejarlos en la mitad. No se cargan imágenes de internet.
- Las anchas (16:9, o una franja como la de Aether, 640x240) dejan más sitio al texto que las cuadradas.

**Idiomas.** A quien juega en español se le muestra `about.es_es.md`, en chino `about.zh_cn.md`, y así con el código de
cualquier idioma del juego. Si no hay, se muestra `about.md`. Las imágenes se comparten.

**Una buena descripción y una buena página**

1. `description`: una o dos frases sobre el aspecto, no una lista de todo. Es lo primero que se lee.
2. La página empieza con una imagen y sigue con lo que cambia el paquete, en una lista corta.
3. Lo que el jugador tiene que saber: cuántos FPS cuesta, qué ajustes necesita, qué apagar si no le gusta.
4. Dónde pedir ayuda, al final.

Una página para empezar:

```markdown
![Una mañana en el valle](about/morning.png)

Una o dos frases: cómo se ve y para quién es.

## Qué cambia

- **Cielo**: ...
- **Agua**: ...

## Conviene saber

> Necesita **Niebla Volumétrica**, activada por defecto.

| Si quieres | Cambia |
| --- | --- |
| Más FPS | Apaga las *nubes* |

¿Algo se ve mal? Dínoslo en [Discord](https://discord.gg/example).
```

`radiante-example` tiene una página con un ejemplo de cada cosa para copiar; Aether tiene una terminada, en dos idiomas.
Un cambio en la página de un paquete en carpeta se ve tras **Actualizar**.

## Construir sobre Radiante PT: `extends`

Con `"extends": "radiante-pt"` (o `"radiante-pt@1"`, la versión de los hooks de Radiante PT para la que está hecho) en
el manifiesto, Radiante pone Radiante PT debajo del paquete al cargarlo:

- **Archivos**: los de Radiante PT y encima los tuyos. Un archivo en la misma ruta sustituye al de Radiante PT.
- **`configs.json`**: se combina. Atributos, texturas, buffers y pases se emparejan por `name`: los tuyos se añaden, y
  una entrada con el nombre de una de Radiante PT solo cambia los campos que des (`{"name": "...", "default_value":
  "..."}` cambia un valor por defecto). Un pase nuevo se ejecuta al final de su etapa salvo que diga `"before"` o
  `"after"` otro pase. Las variables del script (`global_variables`) se emparejan por nombre; los `commands` que des
  sustituyen a los de Radiante PT, y un comando `{"base": true}` entre ellos ejecuta ahí los de Radiante PT.
- **`lang/*.lang`**: los nombres de Radiante PT y después los tuyos.

Las reglas exactas están en el [diseño, sección 5](../dev/shader-packs.md#5-inheritance-and-hook-points) (en
inglés).

Con [Radiante Flux](opciones/calidad-y-escalado.md#los-trazadores) (el de por defecto), que es lo único que hay en un teléfono
Android, el mundo se dibuja con otros pases más pequeños, la sección `"ray_query"` de su
`configs.json`. Un paquete que lo extiende los recibe también, y sus hooks cuentan ahí igual que en Radiante PT. Lo que
un paquete cambia en las señales que Radiante PT da a NRD (un limpiador de ruido propio) ahí no tiene sobre qué actuar. Un
paquete que sustituye archivos que solo lee Radiante PT (en `pt/`, o en `world/` fuera de `world/phone/`) lo dibuja Radiante PT
aunque esté elegido Flux, así que se ve como lo hiciste; la pantalla de paquetes de shaders lo dice. Si el tuyo funciona en los
dos, dilo con `"flux?"` en `"requires": {"features": [...]}`. Un paquete que no extiende Radiante PT
necesita para él su propia sección `"ray_query"`; sin ella lo dibuja Radiante PT, y en un teléfono se rechaza.

## Hooks

Radiante PT llama a una pequeña función en los sitios que un paquete suele querer cambiar. Cada una es un archivo en
`hooks/` que en Radiante PT no hace nada; pon tu propio archivo en la misma ruta:

| Archivo | Función | Qué puedes hacer ahí |
| --- | --- | --- |
| `hooks/surface.glsl` | `hookSurface(inout SampledSurface surface, uint surfaceFlags, uint bounce)` | Cambiar el color, la rugosidad, la normal o el brillo de una superficie tras leer sus texturas. `radianteIsLeaves(surfaceFlags)` y las demás pruebas de `radiante/v1/surface.glsl` dicen qué se golpeó. `hookTexelCentre(surface.uv, surface.worldPos)` da el centro del texel golpeado; mover `surface.worldPos` ahí y ajustar `g_hookViewDir` ilumina y refleja por texel (mira el paquete Pixelated Lighting). Algo que cambia solo en cada fotograma (un parpadeo, un brillo) llama a `hookChangesEveryFrame()`, para que DLSS Ray Reconstruction no lo borre mientras la cámara está quieta |
| `hooks/ray_origins.glsl` | `vec3 hookShadowOffset()`, `vec3 hookReflectionOffset()` y, opcional, `float hookShadowSoftness()` (1 deja las sombras suaves del sol y la luna de radiante-pt, 0 las hace duras; el archivo que la tiene lo dice con `#define RADIANTE_HOOK_SHADOW_SOFTNESS 1`). También opcionales, cada una con su define: `bool hookPlayerShadow(uint light)` (`RADIANTE_HOOK_PLAYER_SHADOWS`) dice si el cuerpo del propio jugador tapa `RADIANTE_PLAYER_BLOCK_LIGHT`, `RADIANTE_PLAYER_HELD_LIGHT` o `RADIANTE_PLAYER_BOUNCE` en primera persona, donde si no solo el sol le da sombra, y `vec3 hookHeldLightPosition(vec3 position)` (`RADIANTE_HOOK_HELD_LIGHT_POSITION`) de dónde sale la luz de lo que lleva en la mano | Mover de dónde salen los rayos de sombra y de reflejo de un impacto, aparte de dónde se ilumina: los rayos de sombra del sol, de las luces de bloque y de las luces en la mano (apuntando a la misma luz), el lóbulo de reflejo, el reflejo del agua y del cristal y los espejos (girados a la vista del punto movido; da a `material_state` `"depth": 4` en tus `textures`). Devuelve desplazamientos desde el impacto, calculados en `hookSurface`; cero deja los de Radiante PT. Mira Pixelated Lighting |
| `hooks/rain_surface.glsl` | `vec3 hookRainPosition(vec3 worldPos)`, `float hookPuddleEdge(float puddle)` | Dónde se calculan los charcos y los anillos de las gotas de lluvia (relativo a la cámara; devuélvelo igual para dejar los de Radiante PT) y lo duro que es el borde de un charco. Mira Pixelated Lighting |
| `hooks/footprints.glsl` | `hookFootprints(inout float soft, inout float packed, inout float slush, inout float snow, inout float wet, inout float rim, vec3 position, uint surfaceFlags)` | Las huellas de jugadores y mobs, cada una de 0 a 1: pisadas en arena y barro (`soft`), nieve apisonada, aguanieve, nieve y agua llevadas a un suelo, y el borde de la huella. Escálalas para huellas más hondas o más tenues, o déjalas en 0 y dibuja las tuyas en `hookSurface`. Mira Aether |
| `hooks/glass_frost.glsl` | `hookGlassFrost(inout float growth, vec3 position)` | Cuánto ha crecido la escarcha de las ventanas, de 0 a 1: Radiante PT la hace crecer mientras nieva; hazla crecer en otros momentos (Aether: en noches frías y despejadas) o nunca. Su color es cosa de `hookSurface`, donde `radianteIsGlassFrost(surfaceFlags)` reconoce un píxel de escarcha |
| `hooks/falling_weather.glsl` | `hookFallingWeather(inout vec3 light, inout vec3 tint, float coverage, vec3 position, bool snow)` | Cómo se ven la lluvia y la nieve al caer: la luz que añade una gota o un copo y lo que deja pasar de lo que hay detrás (`snow` dice cuál). Radiante pone lo que la cámara ve de ellas sobre la imagen terminada, después del denoiser, así que nunca se emborronan. Mira Neon Dusk, cuya lluvia y nieve brillan |
| `hooks/weather_surface.glsl` | `hookWeatherSurface(inout float wetness, inout float puddle, inout float frost, inout float snow, vec3 position, vec3 normal, uint surfaceFlags, vec2 exposure)` | Tu propia lluvia y nieve en cualquier superficie y con cualquier clima: cambia cuánto se moja, cuánta agua estancada, escarcha y nieve pone Radiante PT (cada una de 0 a 1), ponlas donde y cuando él no las pone (cuevas húmedas, escarcha de noche, nieve en cualquier bioma), o déjalas en 0 y dibuja las tuyas en `hookSurface`; `exposure` es cuán expuesta está la cara a la lluvia (x) y a la nieve (y) |
| `hooks/direct_light.glsl` | `hookDirectLight(SampledSurface surface, vec3 viewDir, vec3 lightDir, float NoL, inout vec3 lightBRDF)` | Cambiar cómo iluminan el sol y la luna una superficie (bandas de cel, luz a través de las hojas cuando `NoL < 0`) |
| `hooks/water.glsl` | `hookWaterAbsorption(inout vec3 extinction)` | Color del agua: lo rápido que se absorbe cada color |
| `hooks/sky.glsl` | `hookSky(inout vec3 radiance, vec3 direction)` | Color del cielo; también tiñe la luz que da el cielo |
| `hooks/clouds.glsl` | `hookCloudLayer(vec3 direction)` | Una capa de nubes sobre el cielo: devuelve su luz (rgb) y cuánto cielo deja ver (a). Se dibuja tras la lluvia y por encima del sol y la luna |
| `hooks/cloud_shadow.glsl` | `hookCloudShadow(vec3 worldPos, vec3 lightDir)` | Cuánta luz del sol o la luna dejan pasar tus nubes hasta una superficie (de 0 a 1) |
| `hooks/stars.glsl` | `hookStars(inout vec3 radiance, vec3 direction)` | Estrellas o auroras en el cielo que ve la cámara; devuelve 0 para ocultar las estrellas de Radiante, 1 para mantenerlas |
| `hooks/sky_emission.glsl` | `vec3 hookSkyEmission(vec3 direction, bool seen)` | Luz que brilla en el cielo (aurora, arcoíris), para todo rayo que llega a él, así que también ilumina el mundo; `seen` es falso para los rayos rebotados en el mundo: dales una versión barata y suave |
| `hooks/celestial.glsl` | `hookSunDisc(inout vec3 radiance, vec3 direction, vec3 sunDirection, vec3 sunLight)`, `hookMoonDisc(...)` | Los discos del sol y la luna: forma, tamaño, color. `sunLight * coverage` brilla como el disco de Radiante; la luz del sol sobre el mundo no cambia |
| `hooks/water_waves.glsl` | `hookWaterWaves(inout float strength, inout float speed, inout float size)` | Lo empinadas, rápidas y largas que son las olas de Radiante (agua realista y Bedrock), cáusticas incluidas |
| `hooks/water_surface.glsl` | `hookWaterSurface(inout SampledSurface surface, vec3 position, float waveHeight)` | Tus propias normales del agua, tinte o espuma en cualquier agua (`waveHeight` es alto en las crestas); `mat.transmission = 0` vuelve opaco un punto |
| `hooks/underwater_fog.glsl` | `hookUnderwaterFog(inout vec3 colour, inout float visibility)` | El color en que se pierde la vista bajo el agua y hasta dónde se ve |
| `hooks/underwater.glsl` | `hookUnderwater(inout vec3 color, vec2 uv)` | La imagen bajo el agua: ondulaciones, un tinte. Va con el pase del gradeo final (`RADIANTE_HOOK_POST_GRADE`) |
| `hooks/dimension_sky.glsl` | `hookNetherSky`, `hookEndSky(inout vec3 radiance, vec3 direction, bool seen)`, `hookNetherFog`, `hookEndFog(inout vec3 colour, inout float density)` | El cielo y la niebla del Nether y del End (el cielo del mundo normal es `hooks/sky.glsl`) |
| `hooks/block_light.glsl` | `hookBlockLight(inout vec3 radiance, uint kind)` | El color y la fuerza de la luz de los bloques: la que dan antorchas, lava o fuego de almas, la que llevas en la mano y el brillo que se ve. No hay id de bloque: las luces se distinguen por su color |
| `hooks/fog.glsl` | `hookFog(float cosTheta, inout vec3 scattering, inout vec3 extinction)` | Bruma y niebla con la luz volumétrica activada |
| `hooks/post_grade.glsl` | `hookPostGrade(inout vec3 color, vec2 uv)` | Gradeo de color de la imagen final. Se activa con `{"RADIANTE_HOOK_POST_GRADE": true}` en `execution_post.global_variables` |

Mantén la guarda `#ifndef`/`#define` del archivo y no copies el define `RADIANTE_HOOK_..._DEFAULT` que tiene el archivo
por defecto. Los ajustes de tu paquete son defines de GLSL, usables en cualquier hook. Déjalos fijos al compilar salvo
que deban cambiar en vivo: Radiante PT solo deja a un paquete dos ajustes `"runtime": true`. Un archivo de hook sigue
solo las actualizaciones de Radiante PT, cosa que un archivo de sombreado copiado no hace.

Las hojas y plantas que se mecen con el viento se mueven fuera del paquete, así que no hay hook para ello; un paquete
puede activar el Viento de Radiante PT por defecto (`{"name": "render_pipeline.module.ray_tracing.attribute.wind",
"default_value": "render_pipeline.true"}` en sus atributos) y ajustar `wind_strength` igual.

### Clima, bioma y hora del día

`#include "common/pack_world.glsl"` en un hook te da el tiempo, el bioma donde está la cámara y la hora del día, en
todos los hooks, también en `post_grade.glsl`:

| Función | Valor |
| --- | --- |
| `radianteTime()` | Segundos de tiempo de juego, que siguen de un día al siguiente y se detienen en pausa: el reloj para todo lo que se mueve solo (nubes, un parpadeo, líneas de barrido). `worldUBO.gameTime` vuelve a empezar cada veinte minutos; este solo tras seis horas de juego |
| `radianteFrame()` | Los fotogramas dibujados hasta ahora, para un patrón que cambia en cada fotograma (un tramado, un grano) |
| `radianteHealth()`, `radianteHurt()` | La vida del jugador, de 0 a 1, y el destello de un golpe: 1 al recibirlo, desaparece en medio segundo |
| `radianteFood()`, `radianteAir()` | La comida y el aire que queda bajo el agua, de 0 a 1 |
| `radianteSpeed()`, `radianteSprinting()`, `radianteOnGround()` | La velocidad del jugador en bloques por segundo (unos 4.3 caminando) y cuánto corre y pisa el suelo, de 0 a 1, suavizado |
| `radianteRain()`, `radianteThunder()` | Lluvia y tormenta, de 0 a 1 (`rainStrength` y `thunderStrength` de Iris) |
| `radianteWaterDepth()`, `radianteWaterWidth()` | La masa de agua en la que está la cámara: la altura de la columna de agua y lo que se extiende a lo ancho, en bloques; 0 fuera del agua |
| `radianteWetness()`, `radianteRainStoppedFor()` | La humedad del aire, la lluvia suavizada para que dure tras llover (`wetness` de Iris), y los segundos desde que paró la lluvia (0 mientras llueve), para lo que sigue a la lluvia durante minutos |
| `radianteBiomeTemperature()`, `radianteBiomeDownfall()` | La temperatura y la humedad (downfall) del bioma |
| `radianteBiomeSnowy()`, `radianteBiomeDry()`, `radianteBiomeRainy()` | De 0 a 1: aquí nieva, aquí no cae nada, aquí llueve |
| `radianteBiomePrecipitation()` | 0 nada, 1 lluvia, 2 nieve (`biome_precipitation` de Iris) |
| `radianteBiomeIs(RADIANTE_BIOME_PALE_GARDEN)` | De 0 a 1: cuánto está la cámara en ese bioma |
| `radianteSunDirection()`, `radianteMoonDirection()`, `radianteSunHeight()` | Dónde están el sol y la luna; la altura del sol, de -1 a 1 |
| `radianteSunAngle()` | 0 amanecer, 0.25 mediodía, 0.5 atardecer, 0.75 medianoche (`sunAngle` de Iris) |
| `radianteDayWeights()`, `radianteSunrise()`, `radianteDay()`, `radianteSunset()`, `radianteNight()` | Cuánto es amanecer, día, atardecer y noche; suman 1 |
| `radianteMoonPhase()`, `radianteMoonLit()` | La fase de la luna, de 0 llena a 7, y cuánto de ella está iluminado |

Los valores del bioma cambian en unos dos segundos cuando la cámara pasa a otro bioma, así que un efecto que dependa
de ellos también se funde. Hay un `RADIANTE_BIOME_<NOMBRE>` para cada bioma vanilla; para uno de un mod, la cabecera
explica cómo calcular su valor a partir de su id. Por ejemplo, una aurora solo donde nieva:
`strength *= radianteBiomeSnowy();` (el port de Mellow lo hace así).

### Ajustes en vivo, bloom y efectos de lente en el gradeo

Un atributo con `"runtime": true` cambia sin recompilar, tanto en los shaders de ray tracing como en los pases de
post: su define lee el uniform del mundo (`worldUBO.packParams`, 256 huecos; Radiante PT usa unos 60). Como el valor
se lee mientras corre el shader, se prueba con `if`, no con `#if`: `if (int(MY_PALETTE) > 1) { ... }`. La paleta y el
tramado de Pixelated Lighting y el gradeo del port de Mellow funcionan así.

`hooks/post_grade.glsl` ve `common/pack_post.glsl`, que los pases de post propios de un paquete también pueden
incluir. Declara `worldUBO` y `skyUBO` (define antes `RADIANTE_POST_UNIFORMS_DECLARED` si tu pase ya los declara) y el
bloom:

| Función | Valor |
| --- | --- |
| `radianteBloom(uv)` | La imagen antes del tone mapping, desenfocada: la pirámide de bloom de Radiante, a la mitad del tamaño de la pantalla, en la escala expuesta (1 es más o menos blanco) |
| `radianteBloomDisplay(uv, strength)` | Lo mismo con tone mapping y codificado para la pantalla, para sumarlo al color del gradeo |
| `radianteAddBloom(color, uv, strength)` | `color` con el bloom sumado como luz; entre 0.05 y 0.3 es un resplandor normal |

La pirámide solo se dibuja para un paquete que la pide: `{"RADIANTE_POST_BLOOM": true}` en
`execution_post.global_variables`, junto a `RADIANTE_HOOK_POST_GRADE` (si no, `radianteBloom` es negro; con el ajuste
Bloom de Radiante activado, la imagen ya lo lleva). Su umbral y su extensión son los ajustes de bloom de Radiante.
Léela en otros puntos para efectos de lente: reflejada por el centro para destellos, estirada para rayas. Para la
aberración cromática, lee `hookPostGradeInput` (la imagen) con un `uv` un poco distinto por canal. El paquete de
ejemplo hace las tres cosas, cada intensidad como ajuste en vivo.

## Tu página de ajustes

Los ajustes que añade tu paquete (los atributos que Radiante PT no tiene) tienen una página propia en los ajustes de
Radiante, con el nombre y el icono del paquete; los ajustes de Radiante PT siguen en las páginas de Radiante. Todas
las claves de abajo son opcionales, el renderizador las ignora, y una clave con un valor del tipo equivocado se salta
con una línea en el registro:

```json
{
    "name": "render_pipeline.module.ray_tracing.attribute.mellow_cloud_opacity",
    "type": "float_range:0.0-0.38",
    "default_value": "0.24",
    "define": "MELLOW_CLOUD_OPACITY",
    "group": "mellow.group.clouds",
    "order": 22,
    "step": 0.02,
    "description": "mellow.desc.cloud_opacity",
    "performance_impact": "low",
    "advanced": false,
    "visible_when": {"attribute": "mellow_cloud_style", "not_equals": 0}
}
```

| Clave | Qué hace |
| --- | --- |
| `group` | El título bajo el que va el ajuste: una clave de tus archivos de idioma (`mellow.group.clouds=Nubes`). Sin ella, el ajuste va arriba de la página |
| `order` | Los ajustes se ordenan por ella (0 por defecto) y luego por su lugar en el archivo; los títulos salen en el orden de su primer ajuste |
| `advanced` | `true`: solo se ve con Avanzado activado, bajo los demás ajustes del grupo |
| `description` | Una clave de idioma para el texto del panel de descripción (o texto tal cual, que se muestra como está) |
| `performance_impact` | `low`, `medium` o `high`: se muestra bajo la descripción como en los ajustes de Radiante |
| `step` | El paso del deslizador para `int_range` y `float_range` (`0.05`, `2`...), contado desde el mínimo |
| `visible_when` | `{"attribute": "...", "equals": valor}`, o `"not_equals"`; el valor puede ser una lista. El ajuste solo se ve mientras el otro coincide. `true`, `"true"` y `"render_pipeline.true"` son el mismo valor, `2` y `"2.0"` también, y un valor de enum puede ser su última parte (`"off"`) |

Los nombres en estas claves (`visible_when`, `presets`) pueden omitir
`render_pipeline.module.ray_tracing.attribute.`. Los ajustes de tipo `vec3` aún no tienen fila.

Los **preajustes** van arriba en `configs.json`, junto a `attributes`: combinaciones con nombre de tus ajustes, que
salen como una fila **Preajuste del paquete** arriba de la página. Elegir uno pone sus valores (en vivo o
recompilando, según cada ajuste); la fila muestra el preajuste con el que coinciden los valores, o Personalizado. Un
preajuste solo cambia tus propios ajustes. Da a todos los preajustes los mismos ajustes, para que nunca haya duda de
cuál está en uso:

```json
"presets": [
    {"name": "mellow.preset.clear", "description": "mellow.preset.clear.desc",
     "values": {"mellow_cloud_amount": 14, "mellow_cloud_opacity": 0.16, "mellow_fog": 0.1}}
]
```

Los **ajustes de Radiante PT** empiezan en los valores por defecto de Radiante PT, el aspecto Bedrock RTX, en un
paquete hecho sobre él. Para que uno empiece en otro valor, ponlo en tu `configs.json` con el mismo nombre y otro valor
por defecto; el resto de la entrada viene de Radiante PT
(`{"name": "render_pipeline.module.ray_tracing.attribute.sun_glow", "default_value": "0.5"}`). El jugador puede
cambiarlo igual. El ejemplo `mellow-port` activa así el Viento. El mapeo de tonos (exposición,
contraste, saturación, bloom) no es del paquete: cambia la imagen en `hooks/post_grade.glsl`.

Los nombres de los grupos, las descripciones y los preajustes van en los mismos archivos `lang/*.lang` que los
nombres de los ajustes, en cada idioma que incluyas. Los paquetes de ejemplo usan todas estas claves.

## Trabajar en un paquete dentro del juego

Pon el paquete en `radiante/shaderpacks/` como carpeta, no como zip, y elígelo.

- **Recarga en caliente**: guarda un archivo del paquete y el juego lo recoge en unos dos segundos. Primero se
  comprueba (se carga y se compila en segundo plano mientras sigues jugando); si compila, la pipeline se vuelve a
  construir con él, igual que al aplicar un ajuste. Si no compila, se queda la imagen que tenías, un aviso muestra el
  primer error, y el informe completo está en la pantalla de paquetes de shaders (**Copiar error**) y en el registro
  del juego.
- `/radiante pack reload` hace lo mismo al momento; `/radiante pack validate [nombre]` comprueba cualquier paquete de
  la carpeta (el activo si no das nombre) sin cambiar a él, y escribe el informe en el chat.
- **Vistas de depuración**: `/radiante debug view <vista>` muestra una de las imágenes del fotograma en lugar de la
  imagen final: `albedo`, `normal`, `roughness`, `metallic`, `emission`, `depth`, `motion` (vectores de movimiento) o
  `flags` (el tipo de superficie: agua, lava, cristal, hojas, plantas...). Los mapas de calor `anyhit` y `bounces`
  muestran las ejecuciones any-hit por píxel en el rayo de cámara y los rayos tras él, de azul con 1 a rojo con 16 o más.
  `/radiante debug view off` vuelve a la
  normal; sin vista, las lista. Radiante Flux las tiene todas menos los mapas de calor, `rain`, `sharc` y `raw_specular`.
  La vista no se guarda.
- Tus propias vistas: lístalas en `configs.json`,
  `"debug_views": [{"name": "wetness", "define": "MY_DEBUG_WET"}]`. El define vale 0, y 1 (o `"value"`) mientras esa
  vista está elegida, así que `#if MY_DEBUG_WET` en cualquier shader muestra lo que quieras, por ejemplo en
  `hookPostGrade`. Un paquete que extiende Radiante PT conserva sus vistas y añade las suyas.

## Comprobar un paquete sin el juego

`examples/shaderpacks/README.md` explica cómo montar un paquete y compilar todos sus shaders sin el juego con las
herramientas de `native/src/tools/`: los errores salen con archivo y línea, como bajo la lista en el juego.
`compile_pack.py --debug-view <vista>` compila también una vista de depuración.

## Qué tiene un paquete

| Parte | Dónde | Notas |
| --- | --- | --- |
| Manifiesto | `configs.json`, `"radiante"` | Nombre, versión, autores, enlaces, licencia, descripción, icono ([su ficha](#la-ficha-y-la-página-de-tu-paquete)) |
| Página | `about.md`, `about.<idioma>.md` | Lo que los jugadores leen del paquete, en Markdown |
| Ajustes | `configs.json`, `"attributes"` | Cada atributo es un ajuste y un define de GLSL; con `"runtime": true` cambia en vivo, sin recompilar |
| Nombres de los ajustes | `lang/en_us.lang`, `es_es`, `zh_cn` | Por el nombre del atributo; también los nombres de grupos, descripciones y preajustes |
| Página de ajustes | `configs.json`, claves de los atributos, `"presets"` | Grupos, orden, descripciones, coste, preajustes ([arriba](#tu-página-de-ajustes)) |
| Pases | `configs.json`, `"passes"` | Pases de ray tracing, compute y pantalla completa, por ejemplo un gradeo después del tone mapping |
| Shaders | las carpetas del paquete, `hooks/` | GLSL, se compilan al elegir el paquete |
| Base | `configs.json`, `"radiante"`, `"extends"` | `radiante-pt@1`: Radiante PT debajo del paquete |

Ayudas útiles: qué golpeó un rayo, con `#include <radiante/v1/surface.glsl>` (`radianteIsLeaves`, `radianteIsPlant`,
`radianteIsWater`, `radianteIsGlass` y una para cada otro tipo de superficie), siempre la del Radiante en el que corre
tu paquete; ruido y color con `#include <radiante/v1/noise.glsl>`, para que el paquete no lleve los suyos
(`radianteHash`, `radianteNoise`, `radianteFbm`, `radianteWorley` en dos y tres dimensiones, un hash por píxel y por
fotograma para tramado y grano, `radianteLuminance`, `radianteSaturate`, de sRGB a lineal y de vuelta); el sol, la
luna y el clima en `worldUBO` y `skyUBO`.

**Texturas por nombre.** Quita `sampled_binding` de una textura en `configs.json` y Radiante le da un número de los
del paquete; el shader la nombra, y el set en el que está, con defines que Radiante pasa a cada compilación:

```glsl
layout(set = RADIANTE_PACK_SET_RAY_TRACING, binding = RADIANTE_TEXTURE_MY_NOISE) uniform sampler2D myNoise;
```

`RADIANTE_TEXTURE_<NOMBRE>` es el nombre de la textura en mayúsculas (todo lo que no sea letra o dígito pasa a `_`);
`RADIANTE_IMAGE_<NOMBRE>` es su enlace de almacenamiento y `RADIANTE_BUFFER_<NOMBRE>` el de un buffer. El set es
`RADIANTE_PACK_SET_RAY_TRACING` en un hook de los shaders del mundo y `RADIANTE_PACK_SET_POST` en un pase de post o en
`hooks/post_grade.glsl`. Así el paquete no contiene ningún número que un Radiante posterior pueda ocupar.

Los números escritos a mano siguen funcionando, del 64 al 119: un paquete que extiende Radiante PT comparte los
números con él, Radiante PT se queda con los más bajos y del 120 en adelante, y dos recursos en el mismo número
impiden que el paquete cargue.

Un ajuste `vec3` aparece en los ajustes del paquete como tres deslizadores, uno por canal, de 0 a 4. Un paquete con pases propios declara esos uniforms
con `#include <radiante/v1/uniforms.glsl>`: `RadianteWorld` (la cámara, la niebla, las luces de las manos, el viento,
sus ajustes en vivo) y `RadianteSky` (el sol y la luna, el clima, el bioma, el agua).

### Un reductor de ruido propio

En los pipelines sin DLSS Ray Reconstruction, Radiante limpia el ruido con NRD. Un paquete puede hacerlo él mismo: pases
de compute que corren después de trazar el mundo, guardan lo que necesitan de un fotograma a otro en texturas propias y
escriben la imagen terminada. El ejemplo `own-denoiser` es uno completo (SVGF, con un historial que se abandona tan
rápido como cambia la luz), en cuatro shaders cortos.

- **Que corra solo ahí.** `VPT_NRD_SIGNALS` vale 1 mientras el pipeline tiene NRD. Úsalo como condición en el script y
  para que tus texturas midan un texel cuando no: `"width": "if(VPT_NRD_SIGNALS, RENDER_WIDTH, 1)"`.
- **Después de todo lo demás.** En `"execution"`, `"commands": [{"base": true}, ...]` ejecuta primero el script de
  Radiante PT y luego tus pases. `"while"` repite un pase; una variable del script es un define en cada shader, con el
  valor que tiene en esa pasada.
- **Avisa.** Escribe la imagen en `out:first_hit_clear` con alfa 1. NRD deja ese píxel como está.
- **Guarda el historial** en texturas con `"shared": true`, con una capa para este fotograma y otra para el anterior, y
  una variable que las intercambie.

Lo que un pase de compute encuentra en el set 3, a la resolución a la que se traza el mundo:

| Enlace | Imagen | Contiene |
| --- | --- | --- |
| 1 | `out:diffuse_albedo_metallic` | rgb el color difuso |
| 2 | `out:specular_albedo` | rgb el color especular; a por encima de 0.9: aquí se acaba de apagar una luz, descarta el historial |
| 3 | `out:normal_roughness` | xyz la normal en el mundo, w la rugosidad |
| 4 | `out:motion_vector` | dónde estaba el píxel en el fotograma anterior menos dónde está, en píxeles |
| 5 | `out:linear_depth` | la profundidad a lo largo del eje de la cámara, en bloques; más de 60000 es el cielo |
| 6 | `out:specular_hit_depth` | hasta dónde llegó el rayo reflejado |
| 8 | `out:first_hit_diffuse_direct_light` | rgb la luz del sol y de las lámparas |
| 9 | `out:first_hit_diffuse_indirect_light` | rgb la luz rebotada, a desde qué distancia vino (0: el rayo de este fotograma fue al reflejo) |
| 10 | `out:first_hit_specular` | rgb la luz reflejada |
| 11 | `out:first_hit_clear` | un color ya terminado, donde su alfa pasa de 0 |
| 12 | `out:first_hit_base_emission` | rgb por a: luz sin ruido, se suma al final |
| 13 | `out:fog_image` | rgb la luz de la niebla, a lo que deja pasar; -1 sin niebla, -2 una de color que añade Radiante |
| 14 | `out:first_hit_refraction` | rgb luz vista a través de la superficie; a desde 2 marca el agua, por debajo de -2 el cristal |

Divide la luz por el color de su superficie antes de desenfocarla y multiplícala después, o se borran las texturas.

**El agua** son dos imágenes en un píxel, lo que refleja y lo que hay debajo, y cada una se limpia por separado. Donde
el alfa de `first_hit_refraction` es 2 o más, restándole 2 dice cuáles muestran una superficie (1 el reflejo, 2 lo que
hay bajo el agua; una vista del cielo no tiene ruido), y las imágenes las guardan en lugar de lo anterior:

| | El reflejo | Bajo el agua |
| --- | --- | --- |
| Luz | `first_hit_specular` rgb | `first_hit_refraction` rgb |
| Color de la superficie | `first_hit_clear` rgb | `diffuse_albedo_metallic` rgb |
| Su normal (octaédrica) | `specular_albedo` rg, desde 0..1 | `first_hit_diffuse_direct_light` xy |
| Profundidad a la que aparece | `first_hit_diffuse_direct_light` w | `first_hit_diffuse_direct_light` z |
| Movimiento | `first_hit_diffuse_indirect_light` zw | `first_hit_diffuse_indirect_light` xy |

**Cristal** delante de una superficie: donde el alfa de `first_hit_refraction` baja de -2, su rgb es lo que refleja el
cristal, que hay que sumar a la imagen, y los canales libres describen la superficie reflejada: su color en
`first_hit_clear` rgb, la profundidad a la que aparece como -2 menos ese alfa, su movimiento en los alfas de
`first_hit_diffuse_direct_light` (x) y `first_hit_specular` (y), y su normal en el alfa de `diffuse_albedo_metallic`:
por 255 es x + 15 y, cada una de 0 a 14 para -1 a 1 de la normal octaédrica.

Pon `denoiser_signals` en `"requires"`: las versiones anteriores de Radiante no separan la luz así,
y con eso sabe Radiante que debe avisar al jugador, en la pantalla de paquetes y en el propio ajuste, de que con
Reconstrucción de Rayos activada DLSS limpia el ruido en su lugar. El resto del paquete funciona igual. Estas imágenes son
de Radiante PT y aún no forman parte de `radiante/v1`, así que un Radiante posterior puede cambiarlas.

## Si algo falla

- Un paquete que no carga o no compila se cambia por Radiante PT, y los mensajes del compilador (archivo y línea)
  aparecen bajo la lista. **Copiar error** los copia. Un cambio en un paquete de carpeta que no compila no se llega a
  construir: el paquete que estaba en marcha se queda.
- Si el juego se cierra probando un paquete, el siguiente inicio vuelve a Radiante PT y dice qué paquete era.
- Los ajustes se guardan por paquete, así que un paquete empieza con sus propios valores, no con los de Radiante PT.
- Un paquete hecho para otro Radiante (`extends` de otra base o versión de hooks, un `api_version` más nuevo, o
  `"requires": {"radiante": ">=..."}` que esta versión no cumple) aparece con el motivo y no se puede elegir.
- Mejor que un número de versión: nombra lo que usa tu paquete en `"requires": {"features": [...]}`, entre `noise`
  (`radiante/v1/noise.glsl`), `clock` (`radianteTime`, `radianteFrame`), `player_state` (`radianteHealth`...),
  `named_resources` (texturas sin enlace), `shadow_softness`, `player_shadows`, `colour_settings` (deslizadores `vec3`),
  `glass_frost` (`hookGlassFrost`, `radianteIsGlassFrost`), `footprints` (`hookFootprints`), `falling_weather`
  (`hookFallingWeather`), `changes_every_frame` (`hookChangesEveryFrame`) y `denoiser_signals`
  ([un reductor de ruido propio](#un-reductor-de-ruido-propio)). Un Radiante sin alguna de ellas muestra el paquete con el nombre que falta
  en vez de fallar al compilarlo, en todas las versiones de Minecraft por igual.
- Una función de la que tu paquete puede prescindir: no la pongas en la lista y usa
  `#ifdef RADIANTE_FEATURE_GLASS_FROST` alrededor del código que la usa. Todo Radiante que la tiene la define para tus
  shaders; uno más antiguo no la define y sigue usando tu paquete, sin esa parte. Neon Dusk lo hace con su nieve y su
  escarcha que brillan. (Puesta con `?`, `"glass_frost?"`, Radiante después de 1.2.0 la ignora, pero 1.2.0 rechaza el
  paquete por ella.)

## Licencia

Radiante y Radiante PT son GPL-3.0, pero un paquete que los usa solo a través de la interfaz para paquetes puede tener
cualquier licencia ([LICENSE-EXCEPTION.md](../../LICENSE-EXCEPTION.md)): las cabeceras `radiante/v1` y los hooks de
`radiante-pt@1` (tus propios archivos de hooks, `common/pack_*.glsl`). Un paquete que copia archivos de Radiante PT o
lee otras partes del renderizador, como `common/shared.hpp` y `util/`, es GPL-3.0. La interfaz crece con cada cabecera que
publica `radiante/v1`.
