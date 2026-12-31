[← Ajustes](../opciones.md) · [Índice](../README.md)

# Cielo y Agua

La sección **Cielo y Agua** del menú (grupos Cielo, Nubes, Niebla, Agua). Lo que el clima deja en el suelo y el aire
de cada bioma están en [Extras](extras.md).

**Cielos del clima.** La lluvia, la tormenta y la nieve tienen cada una su cielo y su luz: la lluvia, un azul pizarra con luz fría; la tormenta, casi índigo con una imagen mucho más oscura; la nieve, un blanco azulado claro y luminoso. El amanecer y el atardecer dejan una franja cálida apagada en el horizonte, y una noche nublada es de un azul profundo. Bajo un techo, la lluvia y la nieve entran por las puertas y bajo los aleros, no a través de las paredes.

![Ajustes de Radiante: Cielo y Niebla](../../images/ui/settings-sky.png)

**Niebla volumétrica.** Niebla apagada y encendida al amanecer.

<!-- compare -->
| Apagada | Encendida |
|---|---|
| ![Apagada](../../images/compare/volumetric-fog-off.webp) | ![Encendida](../../images/compare/volumetric-fog-on.webp) |

Los valores por defecto son los de radiante-pt, el aspecto Bedrock RTX ([bedrock-rtx.md](../bedrock-rtx.md)).

| Control | Rango / Valores | Por defecto | Qué hace |
|---|---|---|---|
| **Atmósfera** | Java · Bedrock | Bedrock | Bedrock: un cielo pintado para cada hora, al estilo de Bedrock RTX; puedes [poner el tuyo](../atmosfera.md). Java: un cielo calculado a partir del aire, cuyos colores siguen los ajustes de la atmósfera en Avanzado. |
| **Nubes** | Apagado · Vanilla · Volumétrico | Vanilla | Cómo se dibujan las nubes. Volumétricas son nubes 3D reales que pueden proyectar sombras y cuestan más tiempo de GPU; Vanilla es más barato (la malla de nube plana de siempre, pero trazada e iluminada); Apagado es lo más rápido. |
| **Altura de las Nubes** | -96 – +320 bloques | 0 | Sube o baja las nubes Vanilla sobre su altura normal. Solo con nubes Vanilla. |
| **Grosor de las Nubes** | 25% – 400% | 100% | Qué tan altas son las nubes Vanilla, frente a los 4 bloques de Minecraft: capas más finas o bloques de nube más altos, siempre en las celdas de Minecraft. |
| **Sombras de Nubes** | Activado / Desactivado | Desactivado | Las nubes volumétricas proyectan sombras suaves en el suelo. Solo con nubes Volumétricas, igual que los tres de abajo. |
| **Cobertura de Nubes** | 0% – 100% | 50% | Cuánto cielo cubren las nubes volumétricas. |
| **Densidad de Nubes** | 0% – 400% | 100% | Qué tan espesas son las nubes volumétricas. |
| **Calidad de Nubes** | 8 – 256 | 64 | Pasos por rayo a través de las nubes volumétricas. Más es más suave y cuesta FPS. |
| **Estrellas** | 100 – 20000 | 3000 | Cuántas estrellas tiene el cielo nocturno. |
| **Estrellas con la Altura** | 0% – 400% | 100% | Cuánto más nítidas se ven las estrellas mientras más alto estés: a 100% brillan el doble desde la cima de una montaña (cerca de Y 190) que a nivel del mar. 0% las deja igual en todas partes. Con Ambiente de Bioma activado también cuenta el aire del bioma: más nítidas sobre desiertos, cumbres y mar abierto, más tenues en la bruma de un pantano o una jungla. |
| **Resplandor del Sol** | 0% – 300% | 100% | El halo alrededor del sol. |
| **Rayos de Luz** | 0% – 1000% | 100% | Haces de luz por ventanas, claraboyas y hojas, hasta unos 48 bloques de ti. Requiere Niebla Volumétrica. |
| **Atenuación del Velo de Niebla** | 0% – 100% | 25% | Cuánto oscurece el aire brumoso cercano lo que hay detrás, como parte de la luz que dispersa. La lava, las luces y el terreno lejanos se funden en la niebla en vez de mantener todo su brillo bajo un velo pálido; 0% solo añade el velo. Requiere Niebla Volumétrica. |
| **Perspectiva Aérea** | 0% – 400% | 0% (apagada) | La neblina propia del aire en la distancia: el terreno lejano, también el de Distant Horizons, se funde con el cielo que tiene detrás, alrededor de un octavo a 16 chunks y dos quintos a 64 a nivel del mar en un día despejado. Más espesa con lluvia, tormenta y en biomas húmedos (jungla, pantano), más fina sobre desiertos y desde una cima, nula en cuevas. Funciona con la Niebla Volumétrica activada o no y con Ambiente de Bioma (sin sumarse a su neblina). 0% la quita; no afecta al rendimiento. |
| **Inicio de la Perspectiva Aérea** | 0 – 1024 bloques | 128 | A qué distancia empieza la neblina lejana. Lo más cercano no se nubla; a partir de ahí la neblina entra a lo largo de la mitad de esa distancia (al menos 32 bloques). Súbelo para dejar más nítido el terreno a tu alrededor. |
| **Trayectoria del Sol** | Vanilla · Inclinada · Personalizada | Vanilla | Vanilla: el sol y la luna pasan directamente sobre la cabeza de este a oeste. Inclinada: la trayectoria se inclina diez grados al sur, así que las sombras del mediodía no caen rectas hacia abajo. Personalizada aparece cuando los ajustes de [Trayectoria del Sol y la Luna](#trayectoria-del-sol-y-la-luna-avanzado) tienen otros valores. |
| **Rotación Vanilla del Sol/Luna** | Activado / Desactivado | Activado | Mantiene los cuadrados del sol y la luna alineados con su trayectoria como en vanilla, en vez de girar al cruzar el cielo. |
| **Cielos de Paquetes de Recursos** | Activado / Desactivado | Activado | Muestra el cielo que dibuja un paquete de recursos, casi siempre el de un servidor, donde sea distinto del de Minecraft: arriba, en los reflejos y en la luz. Desactivado, queda siempre el cielo de Radiante. |
| **Niebla Volumétrica** | Activado / Desactivado | Activado | Marcha por el aire con rayos: la luz del sol y la luna se dispersan en él, y árboles y terreno proyectan haces de luz a través de él. Cuesta notablemente más tiempo de GPU que la neblina simple. Por defecto es el volumen de niebla propio de Bedrock. |
| **Estilo de Niebla** | Froxel · Radiante | Froxel | Froxel: rejilla 3D de luz fija al mundo alrededor de la cámara, iluminada por celda y conservada entre fotogramas, así la niebla no se mueve al mirar alrededor; haces más nítidos, las luces de bloque brillan en la niebla, y cuesta menos. Radiante: cada píxel recorre el aire; sigue las superficies exacto pero cuesta más. Oculto mientras la Niebla Volumétrica de Bedrock (Avanzado, activa por defecto) nubla el aire con su propio volumen. |
| **Intensidad de Niebla Volumétrica** | 0% – 400% | 60% | Qué tan denso es el aire que muestra los rayos de sol y de luz. No afecta al rendimiento — solo el número de muestras (en [Rendimiento](rendimiento.md)) lo hace. |
| **Distancia de Niebla** | 48 – 192 bloques | 128 | Hasta dónde llegan la niebla volumétrica y los rayos de luz. |
| **Olas del Agua** | 0% – 400% | 100% | Qué tan agitada es la superficie del agua. 0% es plana como un espejo. |
| **Turbidez del Agua** | 0% – 400% | 15% | Qué tan rápido se desvanece la vista bajo el agua. Menos es más claro, y deja llegar más luz y color al fondo. 100% es la extinción completa de Bedrock. |
| **Rayos de Luz Bajo el Agua** | 0% – 400% | 100% | Haces de sol que atraviesan la superficie cuando estás bajo el agua. |

Con la Niebla Volumétrica de Bedrock activada (en Avanzado, por defecto) el aire lo nubla
el volumen propio de Bedrock, de 50 bloques: muestra la niebla del bioma (con Ambiente de Bioma activado) y los
rayos de luz (Rayos de Luz e Intensidad de Niebla Volumétrica fijan cuánto). No usa Distancia de Niebla ni Calidad
de Niebla Volumétrica: esas filas salen en gris y lo dicen. La neblina en la distancia más allá es la Perspectiva
Aérea.

## Trayectoria del Sol y la Luna (avanzado)

Con **Avanzado** activado, el grupo Trayectoria del Sol y la Luna ajusta a mano el recorrido del
cielo. Todo lo que usa el sol o la luna lo sigue al instante, sin reconstruir: el cielo y su
resplandor, las sombras, las nubes, la niebla y los rayos de luz, el agua y la iluminación de
Bedrock RTX.

| Control | Rango / Valores | Por defecto | Qué hace |
|---|---|---|---|
| **Inclinación del Sol** | -45° – 45° | 0° | Cuánto se inclina la trayectoria del sol respecto a la vertical: positivo al sur, negativo al norte. El sol sigue saliendo y poniéndose a la misma hora. Inclinada es 10°. |
| **Rotación de la Trayectoria del Sol** | -180° – 180° | 0° | Gira la trayectoria por el cielo; positivo la gira en sentido horario visto desde arriba, moviendo la salida del sol del este hacia el sur. |
| **Rotación del Sol** | -180° – 180° | 0° | Gira el cuadrado del sol sobre su propio centro. Solo cambia cómo se ve. |
| **La Luna Sigue al Sol** | Activado / Desactivado | Activado | La luna cruza por la trayectoria del sol, opuesta a él, como en vanilla. Desactivado, usa los dos ajustes de abajo; sigue saliendo cuando el sol se pone. |
| **Inclinación de la Luna** | -45° – 45° | 0° | La inclinación propia de la luna, como Inclinación del Sol. Solo con La Luna Sigue al Sol desactivado. |
| **Rotación de la Trayectoria de la Luna** | -180° – 180° | 0° | El giro propio de la luna, como Rotación de la Trayectoria del Sol. Solo con La Luna Sigue al Sol desactivado. |
| **Rotación de la Luna** | -180° – 180° | 0° | Gira el cuadrado de la luna sobre su propio centro. Solo cambia cómo se ve. |

Con el trazado de rayos apagado, Minecraft dibuja su propio cielo, que mantiene la trayectoria
vanilla.
