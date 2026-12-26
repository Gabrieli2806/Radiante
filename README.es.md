# Radiante

**Path tracing para Minecraft Java**, sobre el propio backend Vulkan de Minecraft. Para Minecraft 26.4.1 y 26.3 (Fabric,
NeoForge y Forge) y 26.2 (Fabric).

[Modrinth](https://modrinth.com/project/radiante) · [CurseForge](https://www.curseforge.com/minecraft/mc-mods/radiante) ·
[Discord](https://discord.gg/DhBbAzugZ9) · [Documentación](docs/es/README.md) ·
[Issues](https://github.com/Gabrieli2806/Radiante/issues) · Idiomas: [EN](README.md) · **ES**

![Radiante con DLAA: una cueva frondosa abierta al amanecer, con rayos de sol en la niebla sobre un estanque](docs/images/scenes/hero.webp)

| Radiante apagado (vanilla) | Radiante encendido (DLAA) |
|---|---|
| ![Un río al anochecer, vanilla](docs/images/compare/river-sunset-off.webp) | ![Un río al anochecer con nubes rosadas y abedules reflejados en el agua](docs/images/compare/river-sunset-on.webp) |
| ![Una rana sobre un nenúfar, vanilla](docs/images/compare/frog-off.webp) | ![Primer plano de una rana naranja sobre un nenúfar, reflejada en el agua](docs/images/compare/frog-on.webp) |

| | |
|---|---|
| ![Un manglar con bruma dorada](docs/images/compare/mangrove-on.webp) | ![Un lago turquesa en una taiga antigua](docs/images/compare/taiga-lake-on.webp) |
| ![Cerezos sobre un barranco, con una montaña nevada detrás](docs/images/compare/cherry-valley-on.webp) | ![Tulipanes y una abeja con el sol bajo detrás](docs/images/compare/tulips-on.webp) |

Dieciocho escenas, cada una con Radiante apagado y encendido: **[Galería](docs/es/galeria.md)**. Hechas en el modo foto con
el resource pack Vanilla RTX.

## Características

- **Path tracing** de todo el mundo: luz del sol, sombras, luz rebotada, reflejos y luces de bloque, en
  Windows y Linux.
- **El aspecto de Bedrock RTX** por defecto, y lectura directa de resource packs `.mcpack` de Bedrock RTX. También
  packs LabPBR.
- **Cielo y clima:** cielo físico, niebla y nubes volumétricas, lluvia con suelo mojado y charcos, un ambiente propio
  para cada bioma.
- **Escaladores:** FSR incluido; DLSS (con Reconstrucción de Rayos) de tu controlador NVIDIA o descargado en el juego, y
  XeSS descargado en el juego. Generación de
  fotogramas hasta 4x y NVIDIA Reflex.
- **Salida HDR**, desenfoque de movimiento y profundidad de campo.
- **Paquetes de shaders** para crear tu propio aspecto con path tracing, y **presets** para guardar y compartir el
  tuyo.
- **Distant Horizons:** su terreno lejano también se traza (experimental).
- **Teléfonos Android** que trazan rayos por hardware ([experimental](#android-experimental)).
- **Ligero:** unos 20 MB por loader. Funciona sobre el dispositivo Vulkan que Minecraft ya crea.

## Requisitos

- Una GPU con trazado de rayos en Vulkan: NVIDIA RTX 20+, AMD RX 6000+ o Intel Arc.
- Windows 10/11 x64, o Linux x86-64 con glibc 2.35+.
- Java 25, y Fabric (con Fabric API), NeoForge o Forge.

Versiones exactas: [Primeros pasos](docs/es/primeros-pasos.md).

## Android (experimental)

El mismo jar funciona en teléfonos cuya GPU traza rayos, con un launcher que ejecute este Minecraft sobre el driver de Vulkan
del propio teléfono. **Por ahora solo se ha probado en un teléfono**, un Galaxy Z Fold 7 (Snapdragon 8 Elite); en otro puede
ir o no.

- Los teléfonos tienen un trazador propio, hecho para sus GPUs. Los ordenadores no lo usan, ni los teléfonos el de ellos.
- Busca 30 FPS o más y el aspecto del ordenador con menos rayos: habrá más ruido y una imagen más suave.
- No tiene parallax, nubes volumétricas, huellas, escarcha en el cristal ni dibujos de luz bajo el agua. Los paquetes de
  shaders funcionan en parte.

Qué hace falta y qué esperar: [Android](docs/es/primeros-pasos.md#android-experimental).

## Instalar

1. Instala Fabric (con Fabric API), NeoForge o Forge para tu versión de Minecraft.
2. Pon el jar de Radiante de ese loader en `mods`.
3. Abre el juego y entra en un mundo. Pulsa `F6` para los ajustes de Radiante.

¿Algo no funciona? Mira [Solución de problemas](docs/es/solucion-de-problemas.md).

## Documentación

| Para | Empieza aquí |
|---|---|
| Jugadores | [Documentación](docs/es/README.md): ajustes, escaladores, HDR, packs de Bedrock, solución de problemas |
| Autores de mods | [Hacer mods para Radiante](docs/es/api.md) |
| Autores de paquetes de shaders | [Crear un paquete de shaders](docs/es/paquetes-de-shaders.md) |
| Quien contribuye | [CONTRIBUTING.es.md](CONTRIBUTING.es.md) y la [documentación de desarrollo](docs/dev/README.md) (en inglés) |

## Licencia

[GPL-3.0](LICENSE), con [permisos adicionales](LICENSE-EXCEPTION.md) para las librerías de NVIDIA e Intel y para los paquetes de
shaders, que conservan su propia licencia si usan solo la interfaz para paquetes de Radiante. Radiante comenzó como un
fork de Radiance y su renderer MCVR. Desde entonces se ha rehecho buena parte, y el proyecto sigue alejándose de ellos.

Radiante no está afiliado, respaldado ni patrocinado por Mojang, Microsoft ni NVIDIA. Minecraft, Minecraft Bedrock,
Bedrock RTX y NVIDIA son marcas de sus dueños; sus nombres se usan solo para describir la compatibilidad con sus
resource packs y el aspecto al que aspiran los valores por defecto de radiante-pt.
