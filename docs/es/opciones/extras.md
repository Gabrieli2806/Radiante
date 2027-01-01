[← Ajustes](../opciones.md) · [Índice](../README.md)

# Extras

Lo que Radiante añade al mundo aparte del trazado de rayos: lluvia que moja el suelo, nieve que cuaja, viento en las
hojas, el aire de cada bioma, la luz de la antorcha que llevas en la mano. Cada cosa se puede apagar por separado.

![Ajustes de Radiante: Extras](../../images/ui/settings-extras.png)

## Clima

| Control | Rango / Valores | Por defecto | Qué hace |
|---|---|---|---|
| **Suelo Mojado con Lluvia** | Activado / Desactivado | Activado | Las superficies a cielo abierto se oscurecen y brillan mientras llueve, y se secan poco a poco. |
| **Charcos** | 0% – 100% | 50% | Cuánta agua estancada deja la lluvia sobre las caras superiores planas de los bloques completos, losas y escalones al aire libre, con Suelo Mojado con Lluvia activado: primero caen gotas de uno o pocos píxeles repartidas por todo el suelo, como los primeros copos de la nieve, y entre ellas crecen charcos con bordes en píxeles que se unen en una capa con anillos en un minuto y medio más o menos de lluvia (en el pasto y la tierra solo los charcos más grandes); luego vuelve a partirse en charcos y se seca en medio minuto después de la lluvia (Tiempo de Secado). Aether, con Pixel Weather apagado, la junta en zonas que se unen. Completa desde 50%; 0% deja solo el suelo mojado. |
| **Nieve y Escarcha en Biomas Fríos** | Activado / Desactivado | Activado | Las superficies a cielo abierto en biomas nevados acumulan escarcha y una capa de nieve que se posa por igual en todas partes a la vez mientras nieva, en copos de unos pocos píxeles, con una franja de nieve en el borde de arriba de los costados de los bloques donde se posa, como el bloque de pasto nevado. Se derrite en anillos irregulares alrededor de antorchas, faroles, hogueras, hornos, lava y luces brillantes como la piedra luminosa y las luces de rana, y alrededor de tus pies si te quedas quieto un par de segundos con una de ellas en la mano (o un cubo de lava), y ese círculo se vuelve a llenar desde el borde cuando sigues caminando; se despeja poco a poco al amainar. Un bloque recién colocado aparece sin nieve y la va juntando como el suelo. Las vallas, muros y paneles llevan nieve en toda parte de arriba que dé al cielo y una franja en el borde superior de sus lados; una antorcha o un farol no la derrite en ellos, solo el fuego, la lava y las fogatas y hornos encendidos. La hierba, la hierba alta y los helechos se cubren de un poco de nieve en las puntas; las flores, los cultivos, los brotes y los arbustos de bayas conservan sus colores. Los caminos de tierra y la tierra de cultivo no la acumulan (Nieve en Caminos y Cultivos). Los cofres y los demás bloques que Minecraft dibuja como entidades la llevan como cualquier bloque, y los animales, monstruos y jugadores con Nieve sobre Criaturas. La nieve no queda bajo el agua, vuelve a posarse por igual donde se fue el agua o la lava, y cae de una trampilla al abrirla. Los jugadores y mobs que caminan sobre la nieve dejan huellas donde pisan, que la nieve que cae vuelve a rellenar; los pies mojados al salir del agua la convierten en aguanieve, y al entrar desde la nieve dejan grumos en el suelo que se derriten y secan en medio minuto. Como los charcos y las ondas, todo se dibuja en píxeles de un dieciseisavo de bloque, como Minecraft dibuja sus texturas (Aether ofrece formas suaves en su lugar). El cristal y los paneles de cristal donde nieva crían un borde irregular de escarcha desde sus cantos, píxeles enteros hasta tres de fondo: el de cada bloque, o con Vidrio sin Bordes solo los cantos exteriores de la lámina unida, de modo que un ventanal queda escarchado en su contorno y limpio en el centro. La escarcha avanza píxel a píxel mientras nieva y se retira por el mismo camino cuando para, y es más fina cerca de una luz (una antorcha, un horno, una hoguera); en su pleno resplandor no se forma. |
| **Nieve sobre Criaturas** | Activado / Desactivado | Activado | Necesita Nieve y Escarcha en Biomas Fríos. La nieve se posa en la cabeza y el lomo de los animales, monstruos y jugadores que están bajo la nevada, en un minuto y medio más o menos. A cubierto se derrite, antes junto al fuego, y en el agua desaparece al momento; correr o recibir un golpe la sacude. Los gólems de nieve, los esqueletos glaciales, los osos polares y lo que vive en el fuego se quedan como son. |
| **Cobertura de Nieve y Escarcha** | 0% – 200% | 100% | Con qué intensidad la escarcha y la nieve fresca cubren las superficies expuestas al nevar en biomas fríos, con Nieve y Escarcha en Biomas Fríos activado. 0% las deja despejadas. |
| **Viento** | Activado / Desactivado | Desactivado | Las hojas, la hierba, las flores, los cultivos, los brotes, la caña de azúcar, las enredaderas y los nenúfares se mecen con el viento a unos 48 bloques de ti, más con lluvia y tormenta; las algas y el kelp se mecen despacio con la corriente. Se mueve la geometría misma, así que las sombras, los reflejos y la luz entre las hojas se mueven con ella. Cambiarlo recarga la geometría del mundo. En un bosque denso cuesta unos 0,6 ms por fotograma en una RTX 5070; desactivado, nada. |
| **Fuerza del Viento** | 0% – 200% | 100% | Cuánto mueve el viento las hojas y las plantas con Viento activado. 0% las deja quietas. |
| **Destello de Rayo** | 0% – 200% | 100% | Con qué intensidad un rayo ilumina el mundo durante una tormenta, desde la dirección del rayo y con sombras. 0% deja solo el brillo del propio rayo. Se apaga con la opción de accesibilidad *Ocultar destellos de relámpagos* del juego. |
| **Humedad** | 0% – 200% | 100% | Cuánto se oscurecen y brillan las superficies mojadas con la lluvia. 0% las deja como secas. |
| **Paredes Mojadas** | 0% – 100% | 80% | Cuánto se mojan las paredes, troncos, mobs y otras caras verticales expuestas a la lluvia, frente al suelo. La parte de abajo sigue seca. |
| **Tiempo de Empapado** | 10 – 600 s | 150 s | Cuánto tarda la lluvia constante en empapar el suelo abierto: se oscurece en segundos y luego el agua se acumula en zonas que se unen en una película al final. |
| **Tiempo de Secado** | 10 – 600 s | 30 s | Cuánto tarda el suelo en secarse después de la lluvia; los charcos se encogen y el último desaparece para entonces. La nieve se derrite por su cuenta, en unos cuatro minutos. |
| **Opacidad de la Lluvia** | 0% – 100% | 0% | Cuánto se ve cada trazo de lluvia. Bajo es agua cayendo fina y casi transparente que atrapa la luz; 100% es la textura de lluvia del pack como una lámina opaca. |
| **Líneas de Lluvia** | 0% – 200% | 100% | Cuánto captan las líneas de lluvia la luz del cielo nublado sobre ellas. 0% deja la lluvia invisible. |
| **Nieve en Caminos y Cultivos** | Activado / Desactivado | Desactivado | La nieve se posa sobre los caminos de tierra y la tierra de cultivo como en el suelo de al lado. Desactivado, no se posa en ellos, como en Minecraft. |

## Mundo

| Control | Rango / Valores | Por defecto | Qué hace |
|---|---|---|---|
| **Ambiente de Bioma** | Activado / Desactivado | Desactivado | El aire y el agua propios de cada bioma, de forma sutil: polvo cálido sobre desiertos, bruma verdosa en pantanos, neblina fría y brillante en la nieve, rojo, turquesa y ceniza en el Nether, violeta en el End; bajo el agua, clara y luminosa junto a la playa, oscura y cerrada en el océano profundo. Se difumina de un bioma al siguiente, no entra en cuevas del Overworld y funciona con o sin Niebla Volumétrica. Más en [Ambiente de Bioma](#ambiente-de-bioma), abajo. |
| **Nubes y Agua Realistas** | Activado / Desactivado | Desactivado | Nubes volumétricas en 3D y olas finas en movimiento en el agua, en lugar del aspecto de Minecraft. Es lo mismo que Nubes: Volumétrico y, en Avanzado, Superficie del Agua: Realista (los dos en [Cielo, niebla y agua](cielo-niebla-agua.md)). Los niveles de calidad no lo cambian; al apagarlo, las nubes vuelven a ser las del nivel. |
| **Espuma y Bruma en el Agua** | Activado / Desactivado | Desactivado (activado en Aether) | Salpicaduras que siguen la corriente del agua que fluye, y rocío y bruma donde una cascada cae al agua, con las partículas propias de Minecraft. El agua quieta sigue en calma. |
| **Aire Caliente** | Activado / Desactivado | Desactivado | El aire sobre la lava, el fuego y las fogatas encendidas tiembla y deforma lo que hay detrás, hasta a 48 bloques. Lo que está delante se queda quieto. Cambiarlo recompila los shaders. |
| **Polvo en la Luz** | Activado / Desactivado | Desactivado | Necesita Niebla Volumétrica. Un polvo fino flota en el sol que entra en cuevas y habitaciones oscuras. Se nota más mirando hacia la luz, y solo donde no estás a cielo abierto. Unos 0,1 ms de la GPU. |
| **Luciérnagas** | Activado / Desactivado | Desactivado | En noches despejadas, grupitos de luciérnagas sobre la hierba y el agua de bosques y pantanos, y junto a los arbustos de luciérnagas en cualquier sitio. Cada una ilumina lo que tiene cerca. Ninguna con **Partículas** de Minecraft en Mínimas. |
| **Ondas Interactivas** | 0% – 200% | 0% (100% en Aether) | Anillos concéntricos y estelas en V que dejan jugadores, botes, mobs, objetos y proyectiles al entrar o moverse por el agua, además de pisadas y caídas en los charcos de lluvia hasta 48 bloques. 0% las apaga. |
| **Vidrio sin Bordes** | Activado / Desactivado | Desactivado | Quita el marco de cada bloque y panel de vidrio: una pared de vidrio se ve como una sola lámina. Apagado por defecto, porque Bedrock muestra cada bloque en su marco. |
| **Intensidad del Ambiente de Bioma** | 0% – 400% | 100% | Qué tan densa es la bruma de cada bioma. 100% es el aspecto ajustado, sutil; no afecta al rendimiento. Requiere Ambiente de Bioma. |
| **Alcance del vidrio continuo** | Bloques y paneles · Solo bloques de vidrio · Solo paneles | Bloques y paneles | Qué vidrio une Vidrio sin Bordes. Requiere Vidrio sin Bordes. |
| **Transparencia del Portal** | 0% – 100% | 50% | Cuánto de la transparencia del resource pack conserva un portal del Nether. 100% es como lo dibuja el pack, 0% es opaco. |

## Jugador

| Control | Rango / Valores | Por defecto | Qué hace |
|---|---|---|---|
| **Luz del Objeto en Mano** | Activado / Desactivado | Activado | Una antorcha o farol en cualquier mano ilumina alrededor. |
| **Brillo de Luz en la Mano** | 0% – 400% | 12% | Lo que llevas en la mano, su resplandor y la luz que proyecta. Requiere Luz del Objeto en Mano. |
| **Sombra en Primera Persona** | Activado / Desactivado | Activado | Dibuja al jugador para sombras y reflejos en primera persona. |

## Ambiente de Bioma

Cada bioma tiene su propio aire y cada tipo de agua su propio aspecto. Está pensado para sentirse
más que para verse: una llanura pierde menos de una décima parte de la vista a diez chunks, y el
aire más denso (un jardín pálido) cerca de un tercio. La bruma pertenece a la distancia y al
horizonte; el cielo por encima queda intacto.

- **Aire.** Un tinte, una densidad y cómo absorbe cada color: el polvo del desierto y las badlands
  vuelve cálida la distancia, la nieve y el hielo dan una neblina fría y brillante, los bosques un
  gris verdoso suave, pantanos y manglares una bruma baja que se queda cerca del agua, y las
  cumbres un aire casi limpio. Se espesa con la lluvia, se aclara con la altura y no entra en
  cuevas.
- **Agua.** Vista desde dentro: clara y luminosa junto a la playa y en océanos cálidos, normal en
  el océano, oscura y cerrada en los océanos profundos (más aún en los fríos), turbia en los
  pantanos. Cuanto más hondo está la cámara, más oscura el agua a su alrededor, y el agua bajo
  techo o en una cueva recibe menos luz que a cielo abierto.
- **Al cruzar una frontera.** Se promedian los biomas a veinte bloques de la cámara y el resultado
  entra poco a poco en un par de segundos, así un bioma se funde con el siguiente y nunca cambia
  de golpe.
- **Packs de Bedrock RTX.** Un `.mcpack` convertido trae su propia niebla y agua por bioma. Sus
  colores, y qué biomas son densos o claros, salen del pack; la intensidad se lleva al mismo rango
  sutil.
- **Biomas de mods y data packs.** No hay nada que configurar: el aspecto se deduce de las
  etiquetas del bioma (pantano, desierto, nevado, tenebroso, mágico, etc., incluidas las etiquetas
  compartidas `c:` de los loaders), de su clima y de sus propios colores de niebla y agua.

## Nether y End

El Ambiente de Bioma también aplica en el Nether y el End, donde no hay cielo que ilumine la
bruma: ahí tiene color propio (rojo en los yermos, carmesí, turquesa, azul ceniza en el valle de
almas, gris en los deltas de basalto, violeta en el End) y se mantiene fina, de modo que nunca
tapa más de la mitad de lo que hay detrás. La
Niebla Volumétrica, en cambio, solo se aplica en el Overworld; en el Nether y el End se usa siempre
la neblina simple, esté activada o no.
