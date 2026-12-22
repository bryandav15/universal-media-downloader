# ==============================================================================
# VANTUS UMD - Universal Media Downloader Dockerfile
# ==============================================================================
# Multi-stage build: compile -> runtime
# ==============================================================================

# ==============================================================================
# BUILD STAGE
# ==============================================================================
FROM maven:3.9.8-eclipse-temurin-17 AS builder

# Set working directory
WORKDIR /app

# Install system dependencies needed for build (git, python, etc.)
RUN apt-get update && apt-get install -y --no-install-recommends \
    git \
    python3 \
    python3-pip \
    && rm -rf /var/lib/apt/lists/*

# Install yt-dlp and imageio-ffmpeg globally for the build
# Using --break-system-packages to bypass PEP 668 restriction on Python 3.12
RUN pip3 install --break-system-packages yt-dlp imageio-ffmpeg

# Clone the repository
RUN git clone https://github.com/bryandav15/universal-media-downloader.git /app

# Build the application (skip tests for faster build)
WORKDIR /app
# Make Maven wrapper executable
RUN chmod +x mvnw
RUN ./mvnw clean package -DskipTests

# ==============================================================================
# RUNTIME STAGE
# ==============================================================================
FROM eclipse-temurin:17-jre-focal

# ==============================================================================
# INSTALL SYSTEM DEPENDENCIES
# ==============================================================================
# Install Python, yt-dlp, FFmpeg, and other required tools
# Upgrade pip first (pip in focal image is too old for --break-system-packages)
RUN apt-get update && apt-get install -y --no-install-recommends \
    python3 \
    python3-pip \
    ffmpeg \
    && rm -rf /var/lib/apt/lists/*

# Upgrade pip to latest version (fixes --break-system-packages compatibility)
RUN python3 -m pip install --upgrade pip

# Create python symlink so applications looking for "python" find python3
RUN ln -sf /usr/bin/python3 /usr/bin/python

# Install yt-dlp and imageio-ffmpeg at runtime
RUN pip3 install yt-dlp imageio-ffmpeg

# Create application user (non-root for security)
RUN useradd -r -s /bin/bash vantus

# Create directories
RUN mkdir -p /opt/vantus/umd /var/vantus/temp_downloads /var/vantus/logs
RUN chown -R vantus:vantus /opt/vantus/umd /var/vantus

# Set working directory
WORKDIR /opt/vantus/umd

# Copy the built JAR from builder stage
COPY --from=builder /app/target/universal-media-downloader-1.0.0.jar app.jar

# Copy static resources
COPY --from=builder /app/src/main/resources/static src/main/resources/static
COPY --from=builder /app/src/main/resources/application.properties src/main/resources/application.properties

# ==============================================================================
# CONFIGURATION
# ==============================================================================
# Environment variables (can be overridden via docker run -e or docker-compose)
# These map to the .env file settings in the VPS guide

# Server configuration
ENV SERVER_PORT=8080
ENV SPRING_APPLICATION_NAME=yt-downloader

# Download directory (mounted volume recommended)
ENV DOWNLOAD_DIR=/var/vantus/temp_downloads

# Tool paths (auto-detected if in PATH, or set explicitly)
ENV VANTUS_PYTHON=/usr/bin/python3
ENV VANTUS_FFMPEG=/usr/bin/ffmpeg

# ==============================================================================
# PERMISSIONS & USER
# ==============================================================================
# Ensure directories are writable by the application user
RUN chown -R vantus:vantus /opt/vantus/umd
RUN chown -R vantus:vantus /var/vantus/temp_downloads
RUN chmod -775 /var/vantus/temp_downloads

# Switch to non-root user
USER vantus

# ==============================================================================
# EXPOSURE & HEALTH
# ==============================================================================
# Expose the application port
EXPOSE 8080

# Health check: verify the app is responding
# SSE connections may take a moment, so use a short timeout with retries
HEALTHCHECK --interval=30s --timeout=10s --start-period=45s --retries=3 \
  CMD curl -f http://localhost:8080/api/video/info || exit 1

# ==============================================================================
# ENTRYPOINT
# ==============================================================================
# Start the application
ENTRYPOINT ["java", "-jar", "app.jar"]

# Default command (can be overridden)
CMD ["--spring.profiles.active=default"]
