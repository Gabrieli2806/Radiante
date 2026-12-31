# Para servidores y paquetes de recursos

Radiante es solo de cliente y un servidor no necesita nada para él. Lo que un servidor dibuja con entidades display y su
paquete de recursos se lee de lo que Minecraft y el formato LabPBR ya tienen:

![Un bosque de noche con dos carteles, un farol y un trozo de suelo iluminado por una luz sin lámpara](../images/api/server-displays.webp)

*Dos `text_display`: el de arriba con `brightness` 15, siempre legible, y el de abajo iluminado por el mundo. El suelo de la
derecha lo ilumina un bloque `minecraft:light`, que no tiene lámpara a la vista.*

| Qué quieres | Cómo |
|---|---|
| Un objeto que dé luz (faros, una lámpara en un sombrero) | `light_emission` en el elemento luminoso de su modelo, o emisión en el mapa `_s` de su textura. La luz sale de delante de las caras que brillan. Una cara de nivel 15 de cuatro por cuatro píxeles de bloque alumbra como una antorcha; las más pequeñas o tenues, menos. Un modelo da cuatro luces como mucho |
| Faros que iluminen el camino | Un elemento luminoso plano (el frente más grande que los lados) con `light_emission` de 13 a 15, o esa emisión en el mapa `_s`. Lanza un haz hacia donde mira su frente, de unos 25 bloques; inclínalo un poco hacia abajo para alumbrar la pista. Un cubo, o un nivel menor, alumbra a todos lados: deja las luces traseras en 12 o menos |
| Un objeto iluminado por el mundo | Nada: el `brightness` de un display no hace brillar un objeto |
| Texto que siempre se lea | Un `text_display` con `brightness` de bloque 15: se ve con sus colores y no da luz. Sin él, al texto lo ilumina el mundo |
| Un objeto de un menú, siempre legible | Un `item_display` con `brightness` de bloque 15 e `item_display` en `gui` |
| Algo medio transparente (un anillo en el suelo, un panel, un efecto) | Dale a su textura la opacidad que quieras: se mezcla con lo que tiene detrás, como en vanilla. A partir del 90% se dibuja sólido. Muchos uno detrás de otro cuestan GPU |
| Luz sin una lámpara a la vista | El bloque `minecraft:light`, una luz blanca de su nivel |
| Personajes hechos con cabezas de jugador por el shader del paquete | Un archivo pequeño, ver [raised-parts.md](../dev/raised-parts.md) (en inglés) |
| Un objeto en la mano animado por el shader del paquete | Un archivo pequeño, ver [baked-items.md](../dev/baked-items.md) (en inglés) |
| Una cámara inclinada hacia un lado (conducir por una pared) | Un mensaje de plugin o un archivo pequeño en el paquete, ver [camera-roll.md](../dev/camera-roll.md) (en inglés) |
| Un cielo propio | Nada: se muestra el cielo que dibujan los shaders de tu paquete, también en los reflejos y en la luz. Un archivo pequeño puede dar el sitio exacto de su sol, ver [pack-sky.md](../dev/pack-sky.md) |
