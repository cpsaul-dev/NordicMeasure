# Mått — Nordic AR Measure & Level

App de medición en Realidad Aumentada y nivel de burbuja para Android, inspirada en el enfoque directo de Apple Measure, con estética nórdica (*Fjord & Birch*) y **Material 3 Expressive**.

## Características

- **Visor AR directo:** abre directamente en la cámara con retícula dinámica, sin menús previos.
- **Motor multi-nivel ARCore (`ArDepthEngine`):**
  - **Raw Depth API** (`RAW_DEPTH_ONLY`) + mapa de confianza cuando el hardware lo soporta.
  - **Depth API** (`AUTOMATIC`) y **Planos ARCore** (horizontales y verticales).
  - **Instant Placement** (`LOCAL_Y_UP`) para fijar puntos al instante sin esperas.
- **Modos de medición:** Línea (multi-segmento, con el ángulo en cada vértice), Área (cálculo 3D por método de Newell), Altura vertical, Rectángulo (3 toques: ancho, fondo, área y perímetro) y Caja (4 toques: dimensiones y volumen).
- **Historial y preferencias persistentes:** las mediciones guardadas, los colores, la unidad y la calibración del nivel se conservan al cerrar la app.
- **Compartir:** resultado, elementos del historial, foto anotada y colores mediante el menú de compartir de Android.
- **Unidades:** `cm`, `m`, `in`, `ft` con tipografía de números tabulares (`tnum`).
- **Nivel de burbuja e Inclinómetro (`LevelSensorManager`):** fusión de sensores (`TYPE_ROTATION_VECTOR`), cambio automático entre nivel plano 2D e inclinómetro vertical, calibración relativa (`0°`) y respuesta háptica al alinear.
- **Material 3 Expressive:** `MaterialExpressiveTheme`, `MotionScheme.expressive()`, `HorizontalFloatingToolbar` y `LoadingIndicator`.

## Compilación

```bash
gradle testDebugUnitTest assembleDebug
```

## Firma de release (Infisical)

El workflow `release.yml` obtiene los secretos de firma de [Infisical](https://infisical.com) mediante OIDC, sin credenciales guardadas en GitHub.

- Secretos en el proyecto de Infisical, entorno `prod`, ruta `/`: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
- Variables del repositorio (Settings > Secrets and variables > Actions > Variables): `INFISICAL_IDENTITY_ID`, `INFISICAL_PROJECT_SLUG` y, opcionalmente, `INFISICAL_DOMAIN` (p. ej. `https://eu.infisical.com`).

Para firmar en local, coloca el keystore en `app/matt-release.jks` y ejecuta Gradle con el CLI de Infisical, que inyecta las contraseñas como variables de entorno:

```bash
infisical login
infisical run --projectId <id-del-proyecto> --env prod -- ./gradlew assembleRelease
```
