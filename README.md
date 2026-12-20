<p align="center">
  <img src="docs/screenshots/logo.svg" alt="Matt logo" width="120">
</p>

<h1 align="center">Matt — AR Measure & Bubble Level for Android</h1>

<p align="center">🇬🇧 English · <a href="#español">🇪🇸 Español</a></p>

**Matt** is a free, open-source Android app that **measures distances with your phone's camera** using augmented reality (AR, ARCore), and doubles as a **bubble level and inclinometer**. No ads, no account, no tracking. Measure lines, areas and heights, pick colors from surfaces, and share the results. Inspired by the direct approach of Apple Measure, with a Nordic look (*Fjord & Birch*) and **Material 3 Expressive**.

## Try it

Join the internal test on Google Play: **<https://play.google.com/apps/internaltest/4700193063854666767>**

## Screenshots

<p align="center">
  <img src="docs/screenshots/camera-permission.png" alt="Camera permission screen" width="260">
  &nbsp;&nbsp;
  <img src="docs/screenshots/color-card.png" alt="Color readout card with hex, RGB, HSL and nearest RAL" width="260">
</p>

> The screenshots are rendered from the app's own Compose screens (Roborazzi), so they contain no personal data. Live AR captures are coming.

## Features

- **Direct AR viewfinder:** opens straight into the camera with a dynamic reticle, no menus first.
- **Multi-level ARCore engine (`ArDepthEngine`):**
  - **Raw Depth API** (`RAW_DEPTH_ONLY`) plus a confidence map when the hardware supports it.
  - **Depth API** (`AUTOMATIC`) and **ARCore planes** (horizontal and vertical).
  - **Instant Placement** (`LOCAL_Y_UP`) to anchor points immediately.
- **Measurement modes:** Line (multi-segment, with the angle at each vertex), Area (3D calculation using Newell's method) and vertical Height.
- **Persistent history and preferences:** saved measurements, colors, unit and level calibration survive closing the app.
- **Share:** results, history items, an annotated photo and colors through the Android share sheet.
- **Units:** `cm`, `m`, `in`, `ft` with tabular-figure typography (`tnum`).
- **Bubble level and inclinometer (`LevelSensorManager`):** sensor fusion (`TYPE_ROTATION_VECTOR`), automatic switch between a flat 2D level and a vertical inclinometer, relative calibration (`0°`) and haptic feedback on alignment.
- **Material 3 Expressive:** `MaterialExpressiveTheme`, `MotionScheme.expressive()`, `HorizontalFloatingToolbar` and `LoadingIndicator`.

## Build

```bash
gradle testDebugUnitTest assembleDebug
```

## Release signing (Infisical)

The `release.yml` workflow fetches the signing secrets from [Infisical](https://infisical.com) via OIDC, with no credentials stored in GitHub.

- Secrets live in the Infisical project, environment `prod`, path `/`: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
- Repository variables (Settings > Secrets and variables > Actions > Variables): `INFISICAL_IDENTITY_ID`, `INFISICAL_PROJECT_SLUG` and, optionally, `INFISICAL_DOMAIN` (e.g. `https://eu.infisical.com`).

To sign locally, put the keystore at `app/matt-release.jks` and run Gradle through the Infisical CLI, which injects the passwords as environment variables:

```bash
infisical login
infisical run --projectId <project-id> --env prod -- ./gradlew assembleRelease
```

---

<a id="español"></a>

## Español

**Pruébala:** únete a la prueba interna en Google Play: <https://play.google.com/apps/internaltest/4700193063854666767>

**Matt** es una app Android gratuita y de código abierto para **medir distancias con la cámara** del móvil mediante Realidad Aumentada (AR, ARCore), con **nivel de burbuja e inclinómetro**. Sin anuncios, sin cuenta, sin rastreo. Inspirada en el enfoque directo de Apple Measure, con estética nórdica (*Fjord & Birch*) y **Material 3 Expressive**.

### Características

- **Visor AR directo:** abre directamente en la cámara con retícula dinámica, sin menús previos.
- **Motor multi-nivel ARCore (`ArDepthEngine`):**
  - **Raw Depth API** (`RAW_DEPTH_ONLY`) + mapa de confianza cuando el hardware lo soporta.
  - **Depth API** (`AUTOMATIC`) y **Planos ARCore** (horizontales y verticales).
  - **Instant Placement** (`LOCAL_Y_UP`) para fijar puntos al instante sin esperas.
- **Modos de medición:** Línea (multi-segmento, con el ángulo en cada vértice), Área (cálculo 3D por método de Newell) y Altura vertical.
- **Historial y preferencias persistentes:** las mediciones guardadas, los colores, la unidad y la calibración del nivel se conservan al cerrar la app.
- **Compartir:** resultado, elementos del historial, foto anotada y colores mediante el menú de compartir de Android.
- **Unidades:** `cm`, `m`, `in`, `ft` con tipografía de números tabulares (`tnum`).
- **Nivel de burbuja e Inclinómetro (`LevelSensorManager`):** fusión de sensores (`TYPE_ROTATION_VECTOR`), cambio automático entre nivel plano 2D e inclinómetro vertical, calibración relativa (`0°`) y respuesta háptica al alinear.
- **Material 3 Expressive:** `MaterialExpressiveTheme`, `MotionScheme.expressive()`, `HorizontalFloatingToolbar` y `LoadingIndicator`.

### Compilación

```bash
gradle testDebugUnitTest assembleDebug
```

### Firma de release (Infisical)

El workflow `release.yml` obtiene los secretos de firma de [Infisical](https://infisical.com) mediante OIDC, sin credenciales guardadas en GitHub.

- Secretos en el proyecto de Infisical, entorno `prod`, ruta `/`: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
- Variables del repositorio (Settings > Secrets and variables > Actions > Variables): `INFISICAL_IDENTITY_ID`, `INFISICAL_PROJECT_SLUG` y, opcionalmente, `INFISICAL_DOMAIN` (p. ej. `https://eu.infisical.com`).

Para firmar en local, coloca el keystore en `app/matt-release.jks` y ejecuta Gradle con el CLI de Infisical, que inyecta las contraseñas como variables de entorno:

```bash
infisical login
infisical run --projectId <id-del-proyecto> --env prod -- ./gradlew assembleRelease
```
