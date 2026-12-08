# Mått — Nordic AR Measure & Level

App de medición en Realidad Aumentada y nivel de burbuja para Android, inspirada en el enfoque directo de Apple Measure, con estética nórdica (*Fjord & Birch*) y **Material 3 Expressive**.

## Características

- **Visor AR directo:** abre directamente en la cámara con retícula dinámica, sin menús previos.
- **Motor multi-nivel ARCore (`ArDepthEngine`):**
  - **Raw Depth API** (`RAW_DEPTH_ONLY`) + mapa de confianza cuando el hardware lo soporta.
  - **Depth API** (`AUTOMATIC`) y **Planos ARCore** (horizontales y verticales).
  - **Instant Placement** (`LOCAL_Y_UP`) para fijar puntos al instante sin esperas.
- **Modos de medición:** Línea (multi-segmento), Área (cálculo 3D por método de Newell) y Altura vertical.
- **Unidades:** `cm`, `m`, `in`, `ft` con tipografía de números tabulares (`tnum`).
- **Nivel de burbuja e Inclinómetro (`LevelSensorManager`):** fusión de sensores (`TYPE_ROTATION_VECTOR`), cambio automático entre nivel plano 2D e inclinómetro vertical, calibración relativa (`0°`) y respuesta háptica al alinear.
- **Material 3 Expressive:** `MaterialExpressiveTheme`, `MotionScheme.expressive()`, `HorizontalFloatingToolbar` y `LoadingIndicator`.

## Compilación

```bash
gradle testDebugUnitTest assembleDebug
```
