# ⚡ VANTUS UMD - Universal Media Downloader

<p align="center">
  <img src="src/main/resources/static/images/vantus-logo.png" alt="VANTUS Logo" width="120" />
</p>

<p align="center">
  <b>Universal Media Downloader</b> es una solución web de alto rendimiento desarrollada en <b>Spring Boot 3</b> + <b>HTML5/CSS3 moderno (Glassmorphism)</b> impulsada por <b>yt-dlp</b> y <b>FFmpeg</b> para descargar video y audio desde más de 1,000 plataformas de internet.
</p>

---

## 🌟 Características Principales

- 🚀 **Descarga de Alta Velocidad**: Integración directa con el motor `yt-dlp` y aceleración de transcodificación con `FFmpeg`.
- 🌐 **Compatibilidad Universal**: Compatible con YouTube, TikTok, Instagram, Twitter / X, Facebook, Twitch, Vimeo, Reddit y más de 1,000 sitios web.
- 🎬 **Selector Inteligente de Calidades**:
  - Calidades recomendadas (4K, 1440p, 1080p 60fps, 720p, etc.).
  - Streams separados de video en alta tasa de bits.
  - Extracción directa de solo audio (MP3, M4A/AAC, WAV, FLAC).
- ⚡ **Progreso en Tiempo Real**: Notificaciones en vivo con Server-Sent Events (SSE) que muestran velocidad en MB/s, ETA, tamaño estimado y porcentaje exacto.
- 💾 **Descarga Directa al Navegador**: Sin configuraciones complejas de rutas; el archivo se transfiere directamente a la carpeta de descargas de tu navegador.
- 🎨 **Interfaz de Usuario de Última Generación**:
  - Diseño Dark Glassmorphism.
  - Iconografía vectorial SVG pura (sin emojis).
  - Identidad de marca oficial **VANTUS**.

---

## 🛠️ Tecnologías Utilizadas

- **Backend**: Java 17, Spring Boot 3.4.3, Maven, Server-Sent Events (SSE).
- **Frontend**: HTML5 Semántico, CSS3 Vanilla Glassmorphism, JavaScript ES6+.
- **Herramientas de Procesamiento**: `yt-dlp`, `FFmpeg`.

---

## 📦 Requisitos Previos

1. **Java Development Kit (JDK)**: Java 17 o superior.
2. **Python 3**: Con `yt-dlp` instalado:
   ```bash
   pip install yt-dlp imageio-ffmpeg
   ```

---

## 🚀 Instalación y Ejecución

1. **Clonar el repositorio**:
   ```bash
   git clone https://github.com/bryandav15/universal-media-downloader.git
   cd universal-media-downloader
   ```

2. **Compilar el proyecto**:
   ```bash
   ./mvnw clean package -DskipTests
   ```
   *(En Windows puedes usar `.\mvnw.cmd clean package -DskipTests`)*

3. **Ejecutar la aplicación**:
   ```bash
   java -jar target/universal-media-downloader-1.0.0.jar
   ```

4. **Abrir en el navegador**:
   Visita: `http://localhost:8080`

---

## 🏢 Desarrollado por

Desarrollado para el ecosistema tecnológico de **[VANTUS](https://vantus.com.mx/)**.
Visita nuestro sitio oficial para conocer más productos y soluciones: [https://vantus.com.mx/](https://vantus.com.mx/)
