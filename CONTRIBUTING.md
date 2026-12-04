# Cómo contribuir

Gracias por tu interés en JQ Radio & Podcasts. Cualquier ayuda es bienvenida: ideas, diseño, código o traducciones.

## Antes de empezar

- **Abre una issue primero** para comentar la propuesta antes de enviar cambios grandes. Así evitamos trabajo duplicado o que no encaje con el proyecto.
- **Emisoras que faltan o con datos incorrectos**: corrígelas directamente en [Radio Browser](https://www.radio-browser.info/). La mejora llega así a todas las aplicaciones que usan esa base de datos.
- Ten presentes los [principios de diseño](README.md#principios-de-diseño): la facilidad de uso decide ante cualquier duda. Una funcionalidad que complique la pantalla principal probablemente no entre.

## Entorno de desarrollo

Requisitos: JDK 17 y el SDK de Android (plataforma 36).

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Enviar cambios

1. Haz un fork y crea una rama a partir de `main`.
2. Mantén los cambios pequeños y centrados en una sola cosa.
3. Comprueba que el proyecto compila (`./gradlew assembleDebug`) y prueba el cambio en un dispositivo o emulador.
4. Sigue el estilo oficial de Kotlin (`kotlin.code.style=official`).
5. Abre una pull request describiendo qué cambia y por qué, y enlaza la issue relacionada.

## Qué no se acepta

- Publicidad, analítica o rastreadores de cualquier tipo.
- Funciones que requieran cuenta de usuario o un servidor propio.
- Claves o secretos de API dentro del código.

## Licencia

Al contribuir aceptas que tu aportación se publique bajo la [licencia MIT](LICENSE) del proyecto.
