[← Volver al índice](README.md)

# Comandos y teclas

## Teclas

Están en los **Controles** de Minecraft, bajo Radiante. Solo la primera viene con una tecla asignada.

| Tecla | Por defecto | Qué hace |
|---|---|---|
| Abrir Ajustes de Radiante | `F6` | Abre los [ajustes](opciones.md), también en Opciones → Ajustes de vídeo → Radiante. |
| Modo foto | Sin asignar | Abre el [modo foto](modo-foto.md) dentro de un mundo. |
| Antes / Después | Sin asignar | Divide la pantalla entre el juego sin Radiante y el mundo trazado ([cómo funciona](opciones.md#cómo-funciona-la-pantalla)). |
| Alternar Trazado de Rayos | Sin asignar | Activa o desactiva el trazado de rayos al instante. |
| Alternar Luz del Objeto en Mano | Sin asignar | Enciende o apaga la luz de la antorcha o el farol que llevas en la mano. |

## Comandos

Se ejecutan en tu juego, así que funcionan en cualquier servidor, menos la galería y el recorrido de biomas.

| Comando | Qué hace |
|---|---|
| `/radiante pack validate [nombre]` | Revisa un paquete de shaders de `radiante/shaderpacks/` sin cambiar a él y dice qué está mal. Sin nombre, el que está en uso. |
| `/radiante pack reload` | Vuelve a compilar el paquete en uso después de editar sus archivos. Solo con paquetes que son una carpeta, no un zip. |
| `/radiante debug view` | Enumera las [vistas de depuración](opciones/otros-y-depuracion.md#vistas-de-depuración) y dice cuál está puesta. |
| `/radiante debug view <vista>` | Muestra una de ellas en lugar de la imagen. Con `off` se vuelve. |
| `/radiante showcase` | Construye al este una galería de catorce salas, cada una con algo que mirar: cristal, luces, agua, plantas, entidades, texto... |
| `/radiante showcase <1-14>` | Te lleva a una sala de la galería. `next` y `back` van a la siguiente y a la anterior. |
| `/radiante showcase blocks` | Coloca al este todos los bloques del juego, por categorías. |
| `/radiante showcase clear` | Quita la galería más cercana, de salas o de bloques, y devuelve el terreno donde se construyó. |
| `/radiante biome` | Te lleva al siguiente bioma de esta dimensión. Con `back`, al anterior. |
| `/radiante biome <nombre>` | Te lleva a ese bioma. Con `list` se ven todos los nombres. |

> [!WARNING]
> `showcase` y `biome` cambian el mundo y te mueven: la galería ocupa el terreno donde se construye hasta que la
> quitas, y los cuadros y marcos que hubiera ahí se pierden. Solo funcionan en un
> mundo de un jugador con los comandos permitidos. Usa un mundo hecho para probar.
