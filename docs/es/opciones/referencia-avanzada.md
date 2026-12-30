[← Ajustes](../opciones.md) · [Índice](../README.md)

# Referencia de ajustes avanzados

<!-- Written by dev/docs.py from the mod's texts and defaults: change those, not this page. -->

Todos los ajustes finos que aparecen con **Avanzado** activado y no tienen sitio en la página de su sección, con su rango y su valor por defecto. Los valores por defecto son el aspecto de Bedrock RTX; no necesitas ninguno para jugar. Un ajuste solo aparece cuando se usa aquello a lo que pertenece: los del escalador con ese escalador, los del denoiser con NRD.

## Calidad

### Escalador

| Control | Rango / Valores | Por defecto | Qué hace |
|---|---|---|---|
| **Preexposición** | 0.0 – 16.0 | 1.0 | Pista de brillo que se pasa a XeSS. Déjala en 1 salvo que XeSS deje estelas o parpadee en escenas muy claras u oscuras. |

## Imagen

### Exposición y Tono

| Control | Rango / Valores | Por defecto | Qué hace |
|---|---|---|---|
| **Gris Medio** | 0.0 – 1.0 | 0.18 | Brillo al que la exposición automática lleva la escena media. Más es más brillante en general. |
| **Luminancia Mín. (Log2)** | -24.0 – 0.0 | -12.0 | Nivel de luz más oscuro, en pasos, que mide la exposición automática. Lo más oscuro se ignora. |
| **Luminancia Máx. (Log2)** | 0.0 – 24.0 | 4.0 | Nivel de luz más brillante, en pasos, que mide la exposición automática. Lo más brillante se ignora. |
| **Porcentaje Bajo** | 0.0 – 1.0 | 0.005 | Parte de los píxeles más oscuros que la exposición automática descarta, para que unas manchas negras no aclaren la imagen. |
| **Porcentaje Alto** | 0.0 – 1.0 | 0.99 | Los píxeles por encima de esta parte quedan fuera de la exposición automática, para que el sol y las lámparas no oscurezcan la imagen. |
| **Exposición Mínima** | 0.0 – 8.0 | 0.01 | Exposición mínima que puede usar la exposición automática. Súbela para que las escenas muy brillantes no se oscurezcan demasiado. |
| **Activar Autoexposición** | Activado / Desactivado | Activado | Ajusta el brillo a la escena, como un ojo. Desactivado usa Exposición Manual. |
| **Porcentaje de Medición Central** | 1.0 – 100.0 | 20.0 | Tamaño de la zona de pantalla que mide el modo Centro, en %. |
| **Exposición Manual** | 0.0 – 8.0 | 1.0 | Exposición fija que se usa con la exposición automática desactivada. Más es más brillante. |
| **Punto Blanco** | 0.0 – 64.0 | 32.0 | Nivel de luz que las curvas de tonos con punto blanco muestran como blanco puro. Más conserva detalle en las luces pero se ve más oscuro. |
| **Recortar Salida** | Activado / Desactivado | Activado | Recorta los colores finales al rango de la pantalla. Déjalo activado. |
| **Bloom** | Activado / Desactivado | Desactivado | La luz intensa se derrama en un resplandor suave a su alrededor. |
| **Intensidad del Bloom** | 0.0 – 4.0 | 0.08 | Cuán fuerte es el bloom. Más da un resplandor más intenso alrededor de la luz. |
| **Dispersión del Bloom** | 0.0 – 1.0 | 0.7 | Cuánto se extiende el bloom. Más da un resplandor más amplio y suave. |
| **Umbral del Bloom** | 0.0 – 64.0 | 1.0 | Brillo por debajo del cual nada produce bloom. 0 deja que todo brille un poco. |
| **Peso Nivel 1 del Bloom (más fino)** | 0.0 – 4.0 | 1.0 | Fuerza del bloom más ceñido, justo alrededor de los puntos brillantes. |
| **Peso Nivel 2 del Bloom** | 0.0 – 4.0 | 1.0 | Fuerza del segundo nivel de bloom, algo más amplio. |
| **Peso Nivel 3 del Bloom** | 0.0 – 4.0 | 1.0 | Fuerza del tercer nivel de bloom, más amplio. |
| **Peso Nivel 4 del Bloom (más ancho)** | 0.0 – 4.0 | 1.0 | Fuerza del bloom más amplio, la bruma que rodea de lejos la luz intensa. |
| **Fin del Contraste de Sombras** | -8.0 – 4.0 | -4.0 | Brillo por debajo del cual actúa Contraste de Sombras. Más alcanza tonos más claros. |
| **Gamma** | 0.5 – 3.0 | 1.0 | Gamma aplicada al final. Cambia cuán brillantes se ven los tonos medios. |
| **Rango dinámico de la curva Bedrock (stops)** | 2.6 – 20.0 | 15.0 | Rango de brillo, en pasos, que la curva estilo Bedrock encaja en pantalla. Más conserva más detalle en sombras con menos contraste. |
| **Máximo aclarado de la curva Bedrock (stops)** | 0.0 – 16.0 | 0.0 | Lo máximo que la curva estilo Bedrock puede aclarar las partes oscuras, en pasos. 0 nunca las aclara. |
| **Pendiente mínima en sombras (curva Bedrock)** | 0.0 – 1.0 | 0.38 | Contraste mínimo que la curva estilo Bedrock mantiene en las sombras. Más evita que las zonas oscuras se vean planas. |
| **Corrección de saturación fílmica** | 0.0 – 2.0 | 1.0 | La corrección de saturación fílmica de Bedrock, que ajusta el color de las zonas claras como una película. 0 la desactiva. |
| **Balance de Color Rojo** | 0.0 – 4.0 | 1.0 | Multiplica el rojo de la imagen. Por encima de 1 es más cálido. |
| **Balance de Color Verde** | 0.0 – 4.0 | 1.0 | Multiplica el verde de la imagen. |
| **Balance de Color Azul** | 0.0 – 4.0 | 1.0 | Multiplica el azul de la imagen. Por encima de 1 es más frío. |
| **Realce de Sombras del Tone Mapping Local** | 0.0 – 1.0 | 0.5 | La parte del Tone Mapping Local con que se aclaran las zonas mucho más oscuras que el resto. Menos mantiene oscuras las cuevas y la noche; 1 las aclara tanto como se bajan las luces. |

### Efectos de Cámara

| Control | Rango / Valores | Por defecto | Qué hace |
|---|---|---|---|
| **Muestras de Desenfoque de Movimiento** | 4 – 16 | 10 | Muestras a lo largo de cada barrido del Desenfoque de Movimiento. Más es más suave y lento. |

## Iluminación

### Luz

| Control | Rango / Valores | Por defecto | Qué hace |
|---|---|---|---|
| **Intensidad de Luz Directa** | 0.0 – 32.0 | 1.0 | Cuán brillantes se ven los bloques que emiten luz al mirarlos directamente. No cambia la luz que proyectan. |
| **Intensidad de Luz Indirecta** | 0.0 – 64.0 | 16.0 | Cuánta luz proyectan sobre su entorno los bloques brillantes y las luces en la mano. Más ilumina más las salas y cuevas. |

## Cielo y Agua

### Nubes

| Control | Rango / Valores | Por defecto | Qué hace |
|---|---|---|---|
| **Nubes en Reflejos** | Activado / Desactivado | Activado | Las nubes volumétricas también se ven en reflejos y a través del cristal y el agua. Desactivado es algo más rápido. |
| **Pasos de Vista de Nubes Reflejadas** | 16 – 24 | 20 | Pasos a través de las nubes vistas en reflejos y a través del cristal. Más es más suave y lento. |
| **Pasos de Luz de Nubes Reflejadas** | 4 – 6 | 5 | Pasos hacia el sol que sombrean las nubes vistas en reflejos. Más es más preciso y lento. |
| **Pasos de Ambiente de Nubes Reflejadas** | 2 – 4 | 3 | Pasos para la luz del cielo en las nubes vistas en reflejos. Más es más preciso y lento. |
| **Rugosidad Máx. para Reflejar Nubes** | 0.0 – 1.0 | 0.12 | Las superficies más rugosas que esto dejan de reflejar las nubes volumétricas. Más las muestra en más superficies, con más coste. |
| **Nubes con Tiempo Despejado** | Pocas · Medias · Muchas | Medias | Cuántas nubes hay con tiempo despejado. |

### Atmósfera

| Control | Rango / Valores | Por defecto | Qué hace |
|---|---|---|---|
| **Radio del Planeta** | 1000.0 – 10000.0 | 6360.0 | Radio del planeta en el modelo del cielo, en km. Cambia el color del horizonte y de los atardeceres. |
| **Radio Superior de la Atmósfera** | 1000.0 – 10000.0 | 6460.0 | Radio del borde exterior de la atmósfera, en km. Más lejos del planeta da una atmósfera más gruesa y brumosa. |
| **Altura de Escala de Rayleigh** | 0.0 – 100.0 | 8.0 | Hasta qué altura llega el aire que vuelve azul el cielo, en km. Más da un cielo más azul y atardeceres más rojos. |
| **Altura de Escala de Mie** | 0.0 – 20.0 | 1.2 | Hasta qué altura llega la bruma cercana al suelo, en km. Más da un cielo más blanco y brumoso. |
| **Anisotropía de Mie** | -0.99 – 0.99 | 0.8 | Cuánto brilla la bruma alrededor del sol. Más da un resplandor más concentrado y brillante. |
| **Tamaño de Cuerpos Celestes** | -1.0 – 1.0 | 0.02 | Ángulo de vista más bajo para el que se calcula el cielo. Por debajo conserva el color del horizonte; más sube esa línea. |

### Agua

| Control | Rango / Valores | Por defecto | Qué hace |
|---|---|---|---|
| **Superficie del Agua** | Vanilla · Realista · Bedrock | Bedrock | La forma de la superficie del agua. Vanilla: la superficie del propio pack. Realista: olas finas en movimiento. Bedrock: el patrón de agua de Bedrock; necesita sus archivos. |

### Niebla

| Control | Rango / Valores | Por defecto | Qué hace |
|---|---|---|---|
| **Niebla Volumétrica de Bedrock** | Activado / Desactivado | Activado | Usa la niebla propia de Bedrock RTX, un volumen de 50 bloques según la niebla del pack, en lugar de la neblina de bioma y la de Radiante. |
| **Brillo Solar de la Niebla de Bioma** | 0.0 – 0.95 | 0.75 | Cuánto brilla la neblina de bioma al mirar hacia el sol. Más da un brillo mayor allí y menor en el resto. |
| **Límite de Brillo de la Niebla** | 0.25 – 16.0 | 4.0 | Limita cuánto puede brillar un punto de la niebla volumétrica. Menos quita destellos; más permite haces de luz más brillantes. |

### Estrellas

| Control | Rango / Valores | Por defecto | Qué hace |
|---|---|---|---|
| **Tamaño Mín. de Estrella** | 0.01 – 4.0 | 0.5 | Tamaño de las estrellas más pequeñas. Cada estrella tiene un tamaño entre este y Tamaño Máx. de Estrella. |
| **Tamaño Máx. de Estrella** | 0.01 – 4.0 | 0.7 | Tamaño de las estrellas más grandes. Cada estrella tiene un tamaño entre Tamaño Mín. de Estrella y este. |
| **Radio de Estrellas** | 1.0 – 4000.0 | 400.0 | A qué distancia se dibuja la cúpula de estrellas. Más lejos hace que cada estrella se vea más pequeña. |

## Rendimiento

### Denoiser

| Control | Rango / Valores | Por defecto | Qué hace |
|---|---|---|---|
| **Fotogramas de Historial** | 8 – 60 | 30 | Cuántos fotogramas se promedia la luz. Más es más estable quieto y deja más estela cuando la luz cambia. Cambia sin recompilar. |
| **Pasadas Espaciales** | 2 – 6 | 5 | Cuántas pasadas del filtro espacial, cada una llega el doble de lejos. Menos es más nítido y con más ruido. Cambia sin recompilar. |
| **Anti Destellos** | Activado / Desactivado | Activado | Quita puntos sueltos muy brillantes, como un rebote que encontró una llama por azar. |

### Renderer

| Control | Rango / Valores | Por defecto | Qué hace |
|---|---|---|---|
| **Modo de Muestreo PBR** | Más Cercano · Bilineal | Más Cercano | Cómo se leen los mapas de normales y de altura del pack. Más Cercano mantiene el aspecto pixelado; Bilineal suaviza entre píxeles. |
| **Modo de División Transparente** | Determinista · Estocástico | Determinista | Cómo reparten el agua y el cristal el reflejo y la refracción. Determinista: ambos se trazan cada fotograma, más nítido. Estocástico: uno al azar por fotograma, más barato pero con más ruido. Solo con Radiante PT. |
| **Usar Jitter** | Activado / Desactivado | Activado | Desplaza la vista una fracción de píxel cada fotograma para que el escalador y el reductor de ruido recuperen el detalle fino. Desactivado tiene más dientes de sierra. |
| **Usar SHaRC** | Activado / Desactivado | Activado | Guarda en caché la luz rebotada en el mundo para que los rebotes extra sean baratos y con menos ruido. Desactivado es más lento y la luz rebotada se ve más oscura. Solo con Radiante PT. |

## Otros

### Otros ajustes

| Control | Rango / Valores | Por defecto | Qué hace |
|---|---|---|---|
| **Límite de Distancia del Agua (Bedrock)** | Activado / Desactivado | Activado | El agua atenúa la luz como mucho a lo largo de 50 bloques, como en Bedrock RTX, para que las vistas largas no se vuelvan negras. |
