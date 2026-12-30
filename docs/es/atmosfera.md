[← Volver al índice](README.md)

# Un cielo propio

![El cielo que dibuja Radiante, del mediodía a la medianoche](../images/sky-hours.webp)

Con **Atmósfera: Bedrock** (Cielo y Niebla), la opción por defecto, Radiante saca el cielo de una imagen con una franja para cada
hora. La imagen viene en el mod y es la misma en Windows, Linux y Android. Pon otra en su lugar y el cielo es tuyo, sin
paquete de shaders ni código.

## Píntalo

1. Crea la carpeta `radiante/atmosphere/` dentro de la carpeta del juego.
2. Pon ahí tu imagen con el nombre `sky.png`. Para partir de la de Radiante, usa
   [`sky.png`](https://github.com/Gabrieli2806/Radiante/tree/mc/26.4/native/src/shader/world/ray_tracing/internal/radiante-pt/textures).
3. Reinicia el juego.

Para volver al de antes, quita el archivo. Si no es una imagen válida, no se usa y el registro lo dice.

### `sky.png`

Nueve franjas de la misma altura, una debajo de otra. Vale cualquier tamaño: la de Radiante mide 64 × 576, así que cada
franja es de 64 × 64.

| Franja, desde arriba | Tarde | Mañana |
|---|---|---|
| 1 | 12:00 PM | 12:00 PM |
| 2 | 1:30 PM | 10:30 AM |
| 3 | 3:00 PM | 9:00 AM |
| 4 | 4:30 PM | 7:30 AM |
| 5 | 6:00 PM, puesta de sol | 6:00 AM, salida del sol |
| 6 | 7:30 PM | 4:30 AM |
| 7 | 9:00 PM | 3:00 AM |
| 8 | 10:30 PM | 1:30 AM |
| 9 | 12:00 AM | 12:00 AM |

- En cada franja, arriba está el cielo sobre tu cabeza y abajo el horizonte.
- A la izquierda queda el lado del sol y a la derecha el contrario.
- Pinta la noche tan clara como haga falta para verla bien. Radiante ya oscurece la tarde y la noche.
- El cielo ilumina el mundo: un cielo verde da sombras verdes.

### `sky_light.png`

Opcional: el color de la luz. Una fila, con la del sol, del mediodía a la puesta, en la mitad izquierda, y la de la luna,
del anochecer a la medianoche, en la derecha.

## En un paquete de shaders

Un paquete que extiende Radiante PT trae su cielo como `textures/sky.png` y `textures/sky_light.png`: ocupan el lugar de los
de Radiante, sin código. El que un jugador tenga en `radiante/atmosphere/` va primero; si tu paquete necesita su cielo, añade
esto a las texturas de su `configs.json`:

```json
{"name": "sky_table", "external_paths": []}
```

Para un cielo calculado con código está el hook `hooks/sky.glsl` ([paquetes de shaders](paquetes-de-shaders.md)).
