# JQ Radio & Podcasts

[![Licencia: MIT](https://img.shields.io/badge/licencia-MIT-green.svg)](LICENSE)
![Versión](https://img.shields.io/badge/versión-0.2.0-blue.svg)
![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2.20-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)
![Android Auto](https://img.shields.io/badge/Android%20Auto-compatible-3DDC84?logo=androidauto&logoColor=white)
![Sin publicidad](https://img.shields.io/badge/publicidad-ninguna-success.svg)
[![PRs bienvenidos](https://img.shields.io/badge/PRs-bienvenidos-brightgreen.svg)](#cómo-contribuir)

> Aplicación nativa de Android, libre y sin publicidad, para escuchar emisoras de radio y podcasts de todo el mundo, también desde el coche con Android Auto.

**Estado: versión 0.2.0, radio, podcasts y mapa funcionando.** Ya están la pantalla principal tipo radio de coche (vertical y horizontal), el buscador de emisoras con España por defecto y la música clasificada por géneros, los favoritos, los podcasts con seguimiento de lo escuchado, la reproducción en segundo plano, el mapa con las emisoras sobre el globo y el servicio para Android Auto (este último aún sin probar en un coche). Faltan las descargas y OPML. El resto del documento describe el objetivo completo.

## Por qué

Las aplicaciones de radio y podcasts que hay en el mercado son casi todas de pago, y las gratuitas vienen cargadas de publicidad. Sin embargo, los datos necesarios (directorios de emisoras, feeds de podcasts) son abiertos. Este proyecto los aprovecha para ofrecer una alternativa:

- **Gratuita y de código abierto** (licencia MIT).
- **Sin publicidad ni rastreadores.**
- **Sin registro.** No hay cuenta ni servidor propio: favoritos, suscripciones y progreso se guardan en el dispositivo.
- **Muy intuitiva.** Es el requisito de diseño principal y prevalece sobre cualquier funcionalidad.

## Principios de diseño

La facilidad de uso decide ante cualquier duda. En la práctica:

1. **Escuchar en un toque.** La pantalla principal funciona como la radio de un coche: los favoritos son botones de memoria listos para pulsar.
2. **Útil desde el primer arranque.** Sin registro, sin asistente de configuración y sin pantallas vacías: la primera vez ya aparecen las emisoras más escuchadas del país del usuario.
3. **Pocas pantallas y pocas opciones.** Cuatro secciones (Inicio, Radio, Podcasts, Mapa) y un buscador. Los ajustes avanzados quedan fuera del camino.
4. **Una sola forma de hacer cada cosa.** Marcar un favorito, reanudar un episodio o buscar funcionan igual en toda la aplicación y en el coche.
5. **Legible y con botones grandes**, pensando en el uso al volante y en personas poco habituadas a la tecnología.

## Funcionalidades previstas

### Pantalla principal: como la radio del coche

- Los favoritos se muestran como **botones de memoria** grandes: un toque y suena.
- **Deslizar a izquierda o derecha** cambia a la emisora favorita anterior o siguiente, igual que pasar de una memoria a otra en el coche. Los botones de anterior y siguiente de la notificación, de los auriculares y del volante hacen lo mismo.
- En el centro, lo que suena: nombre y logotipo de la emisora y, si la emisora lo anuncia en su emisión, el **título de la canción o del programa** (no todas lo hacen).
- Con el teléfono en horizontal, la pantalla se parte como en un coche: el dial a la izquierda y los botones de memoria a la derecha.
- El orden de los favoritos lo decide el usuario arrastrándolos.
- **Reproducción en segundo plano**: al minimizar la aplicación o apagar la pantalla, el audio sigue sonando, con controles en la notificación y en la pantalla de bloqueo.

### Radio

- **España primero.** Las emisoras españolas son la prioridad del proyecto: se muestran destacadas por defecto, agrupadas por cadenas nacionales, autonómicas y locales, y son las que se revisan con más cuidado (nombre, logotipo, emisión que funciona). El resto del mundo está a un toque.
- Catálogo mundial de emisoras (decenas de miles) procedente de datos abiertos.
- Buscador por nombre y filtros por **país, región y tipo** (música, noticias, deportes, tertulia).
- **Música clasificada por géneros**: pop, rock, latina, flamenco y copla, electrónica, éxitos de siempre, urbana, jazz y soul, clásica. Se pueden ver todos agrupados o elegir uno.
- **Emisoras favoritas**, con acceso inmediato desde la pantalla de inicio.
- Emisoras escuchadas recientemente.

### Mapa: las radios sobre el globo

- Un globo terráqueo que se gira con el dedo, con las emisoras situadas en su lugar de origen.
- Al acercarse a una zona aparecen sus emisoras; un toque sobre una y empieza a sonar.
- Es una sección aparte, pensada para descubrir, que no complica la pantalla principal.
- Solo aparecen las emisoras que tienen coordenadas en el catálogo; el resto sigue disponible en el buscador.
- Vista general con las emisoras más escuchadas del mundo; al acercarse se cargan las de la zona. Las que comparten el mismo punto (una ciudad, o el centro de un país cuando el catálogo no sabe más) se ofrecen en una lista.

### Podcasts

- Búsqueda de podcasts en directorios abiertos y suscripción **por URL de feed RSS**, lo que cubre cualquier podcast público, incluidos los alojados en iVoox, Spotify for Creators y similares, siempre que publiquen RSS.
- Suscripciones con detección de episodios nuevos.
- **Seguimiento del progreso**, que es la pieza central de esta parte:
  - Cada episodio tiene un estado visible: *sin empezar*, *en curso* (con el punto exacto y el tiempo restante) o *escuchado*.
  - Al volver a un episodio, la reproducción continúa donde se dejó.
  - Lista "Estoy escuchando" al principio de la pestaña, seguida de "Mis favoritos", y contador de episodios pendientes por podcast.
  - Marcar manualmente como escuchado o no escuchado.
- Descarga de episodios para escuchar sin conexión.
- Velocidad de reproducción y saltos adelante y atrás.
- Importación y exportación de suscripciones en **OPML**, para entrar y salir de la aplicación sin perder nada.

### Android Auto

- Navegación por favoritos, recientes, "Continuar escuchando" y suscripciones desde la pantalla del coche.
- Búsqueda por voz ("pon Radio Nacional").
- Interfaz conforme a las plantillas de medios de Android Auto, pensada para usarse sin distracciones.

## Fuentes de datos

| Contenido | Fuente | Clave de API | Notas |
|---|---|---|---|
| Emisoras de radio | [Radio Browser](https://www.radio-browser.info/) | No | Base de datos comunitaria y abierta, con licencia PDDL 1.0 (dominio público). Búsqueda por nombre, país, región, idioma y etiqueta, y coordenadas geográficas para el mapa. |
| Directorio de podcasts | [Podcast Index](https://podcastindex.org/) | Sí (gratuita) | Índice abierto de podcasts. |
| Directorio de podcasts (alternativa) | [iTunes Search API](https://performance-partners.apple.com/search-api) | No | Búsqueda sin clave, con límite de peticiones. |
| Episodios | Feed RSS de cada podcast | No | El estándar que usan todos los directorios. La aplicación lee el feed directamente. |
| Mapa base | [OpenFreeMap](https://openfreemap.org/) | No | Teselas vectoriales libres a partir de OpenStreetMap, sin clave ni registro. |

Aclaraciones:

- **Radio Browser** es la misma fuente que publica el catálogo [aGIS Open Geodata](https://agis-eu.stratosgs.com/es/open-geodata/) como capa de emisoras geolocalizadas, de donde nace la idea de la sección Mapa.
- **iVoox** no ofrece una API pública, pero sus podcasts publican feed RSS, así que se pueden añadir por URL o encontrar a través de los directorios anteriores.
- **Google Podcasts** cerró en 2024 y no es una fuente disponible.
- La aplicación no aloja ni redistribuye audio: reproduce las emisiones y episodios desde los servidores de sus propietarios.

### Directorio de podcasts

La aplicación usa el directorio de iTunes (búsqueda y lista de populares en España), que no necesita clave. Podcast Index exige firmar las peticiones con una clave y un secreto que no pueden publicarse dentro de una aplicación de código abierto, así que queda como opción futura para quien compile con su propia clave. Añadir un podcast por su dirección RSS funciona siempre, sin depender de ningún directorio.

## Arquitectura técnica prevista

| Área | Tecnología |
|---|---|
| Lenguaje | Kotlin |
| Interfaz | Jetpack Compose y Material 3 |
| Reproducción | AndroidX Media3 (ExoPlayer y `MediaLibraryService`) |
| Android Auto | El mismo `MediaLibraryService`, que expone el árbol de contenidos al coche |
| Datos locales | Room (favoritos, suscripciones, episodios, progreso) y DataStore (ajustes) |
| Mapa | [MapLibre GL JS](https://maplibre.org/) con proyección de globo, incluido en la aplicación y mostrado en un WebView (la versión nativa de MapLibre aún no dibuja el globo) |
| Red | Retrofit u OkHttp con kotlinx.serialization, y un analizador de RSS |
| Tareas en segundo plano | WorkManager (actualización de feeds, descargas) |
| Inyección de dependencias | Manual, desde la clase `Application` (el proyecto es pequeño; se revisará si crece) |

Un único servicio de reproducción atiende al teléfono, a la notificación y a Android Auto, de modo que el estado (qué suena, por dónde va) es el mismo en todas partes.

### Nota sobre Android Auto y la distribución

Android Auto solo muestra por defecto las aplicaciones instaladas desde Google Play. Las compilaciones propias o instaladas desde otros orígenes requieren activar "Fuentes desconocidas" en los ajustes de desarrollador de Android Auto. Para que cualquier usuario pueda usarla en el coche, la aplicación tendrá que publicarse en Google Play y superar su revisión de calidad para coches.

## Compilar e instalar

Requisitos: JDK 17 y el SDK de Android (plataforma 36).

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Para verla en Android Auto con una compilación propia: en el teléfono, abrir los ajustes de Android Auto, pulsar diez veces sobre "Versión" para activar los ajustes de desarrollador y, en ese menú, marcar "Fuentes desconocidas".

## Hoja de ruta

1. **Base del proyecto** (hecho): estructura Gradle, navegación, tema, servicio de reproducción en segundo plano.
2. **Radio** (hecho en lo esencial): pantalla principal tipo radio de coche, favoritos, buscador con filtros por país, región y género. Falta agrupar las emisoras españolas por cadenas nacionales, autonómicas y locales, la lista de recientes en el teléfono y ordenar favoritos arrastrando (hoy se ordenan con una pulsación larga).
3. **Android Auto para radio** (implementado, sin probar en coche): favoritas, recientes, España y búsqueda por voz.
4. **Podcasts** (hecho): búsqueda, populares en España, añadir por RSS, seguir podcasts, episodios con estado (sin empezar, en curso, escuchado), "Estoy escuchando", favoritos con estrella, populares y exploración por temática, reanudar donde se dejó, velocidad y saltos.
5. **Podcasts sin conexión**: descargas, actualización de feeds en segundo plano (hoy se actualizan al abrir la aplicación), OPML.
6. **Android Auto para podcasts** (implementado, sin probar en coche): "Continuar" y podcasts seguidos.
7. **Mapa** (hecho): globo con las emisoras geolocalizadas, agrupadas al alejarse, y reproducción con un toque.
8. **Publicación**: Google Play y F-Droid.

## Privacidad

- Sin cuentas, sin analítica y sin publicidad.
- Todos los datos del usuario permanecen en el dispositivo.
- Las únicas conexiones de red son las consultas a los directorios indicados arriba, las teselas del mapa y las propias emisiones o descargas de audio.
- Política completa en [PRIVACY.md](PRIVACY.md).

## Cómo contribuir

El proyecto está empezando y cualquier ayuda es bienvenida: ideas, diseño, código o traducciones. La mejor vía es abrir una *issue* para comentar la propuesta antes de enviar cambios. Los detalles están en [CONTRIBUTING.md](CONTRIBUTING.md).

Si una emisora falta o tiene datos incorrectos, lo más útil es corregirla directamente en [Radio Browser](https://www.radio-browser.info/): así la mejora llega a todas las aplicaciones que usan esa base de datos.

## Licencia

[MIT](LICENSE). El contenido de las emisoras y de los podcasts pertenece a sus respectivos propietarios.
