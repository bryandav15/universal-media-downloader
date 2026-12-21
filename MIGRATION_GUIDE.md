# 🚀 VPS Migration Guide: VANTUS UMD Universal Media Downloader

## Overview
This guide explains how to migrate the VANTUS UMD application to a VPS and configure it with your Cloudflare domain.

## ✅ Prerequisites

### VPS Requirements
- **OS**: Linux (Ubuntu 22.04+ recommended)
- **RAM**: Minimum 2GB (4GB+ recommended for concurrent downloads)
- **Storage**: 20GB+ SSD for downloads
- **CPU**: 2+ cores

### Required Software on VPS
1. **Java JDK 17**
2. **Python 3** + `yt-dlp` package
3. **FFmpeg** (must be in PATH)
4. **Git** (optional, for cloning repo)

---

## 📦 Step 1: Initial VPS Setup

### Update System
```bash
sudo apt update && sudo apt upgrade -y
```

### Install Java JDK 17
```bash
sudo apt install -y openjdk-17-jdk
java -version
# Should output OpenJDK 17.x.x
```

### Install Python3 and yt-dlp
```bash
sudo apt install -y python3 python3-pip
pip3 install yt-dlp imageio-ffmpeg
```

### Install FFmpeg
```bash
sudo apt install -y ffmpeg
ffmpeg -version
# Verify it's in PATH
```

### Install Git (optional)
```bash
sudo apt install -y git
```

---

## 📁 Step 2: User & Directory Setup

### Create Application User
```bash
sudo useradd -r -s /bin/bash vantus
```

### Create Directory Structure
```bash
sudo mkdir -p /opt/vantus/umd
sudo mkdir -p /var/vantus/temp_downloads
sudo mkdir -p /var/vantus/logs

# Set permissions
sudo chown -R vantus:vantus /opt/vantus/umd
sudo chown -R vantus:vantus /var/vantus
sudo chmod -775 /var/vantus/temp_downloads
```

---

## 📂 Step 3: Application Deployment

### Option A: Clone from GitHub
```bash
sudo -u vantus git clone https://github.com/bryandav15/universal-media-downloader.git /opt/vantus/umd
cd /opt/vantus/umd
```

### Option B: Upload existing build
Copy the `target/universal-media-downloader-1.0.0.jar` file to `/opt/vantus/umd/`

### Build the Application (if cloning)
```bash
./mvnw clean package -DskipTests
```

---

## ⚙️ Step 4: Environment Configuration

### Create `.env` file
```bash
sudo -u vantus nano /opt/vantus/umd/.env
```

Add the following configuration:
```
# Server Configuration
SERVER_PORT=8080
SPRING_APPLICATION_NAME=yt-downloader

# Download Directory
DOWNLOAD_DIR=/var/vantus/temp_downloads

# Environment Flags (set if tools are in non-standard locations)
VANTUS_PYTHON=/usr/bin/python3
VANTUS_FFMPEG=/usr/bin/ffmpeg
```

### Set Environment Variables Permanently
```bash
echo 'export VANTUS_PYTHON=/usr/bin/python3' | sudo tee -a /etc/environment
echo 'export VANTUS_FFMPEG=/usr/bin/ffmpeg' | sudo tee -a /etc/environment
```

---

## 🛠️ Step 5: Systemd Service

### Create Systemd Service File
```bash
sudo nano /etc/systemd/system/vantus-umd.service
```

Add the following content:
```ini
[Unit]
Description=VANTUS UMD - Universal Media Downloader
After=network.target
Wants=network.target

[Service]
Type=simple
User=vantus
Group=vantus
WorkingDirectory=/opt/vantus/umd
EnvironmentFile=/opt/vantus/umd/.env
ExecStart=java -jar target/universal-media-downloader-1.0.0.jar
Restart=always
RestartSec=10
StandardOutput=append:/var/vantus/logs/umd.out.log
StandardError=append:/var/vantus/logs/umd.err.log

[Install]
WantedBy=multi-user.target
```

### Enable and Start the Service
```bash
sudo systemctl daemon-reload
sudo systemctl enable vantus-umd
sudo systemctl start vantus-umd
```

### Check Service Status
```bash
sudo systemctl status vantus-umd
journalctl -u vantus-umd -f  # Follow logs
```

---

## 🌐 Step 6: Cloudflare Domain Configuration

### 6.1 DNS Records in Cloudflare

Log in to your Cloudflare dashboard and:

1. **A Record** (for `@` and `www`):
   - Name: `@` or `www`
   - Type: A
   - Value: **VPS IP Address**
   - Proxy Status: 🌤️ DNS only or 🌐 Proxied (depending on preference)
   - TTL: Auto

2. **AAAA Record** (IPv6 if applicable):
   - Name: `@` or `www`
   - Type: AAAA
   - Value: Your VPS IPv6 address

### 6.2 SSL/TLS Settings

In Cloudflare → Domain → SSL/TLS:

- **Mode**: Select `Full` or `Full (strict)`
  - `Full`: Uses Cloudflare certificate, origin uses your cert
  - `Full (strict)`: Requires valid origin certificate
  
- **Automatic HTTPS Rewrites**: ON
- **HSTS**: Enable (recommended)

### 6.3 Cloudflare Proxy Settings

- If you want the app accessible via HTTPS through Cloudflare: Keep proxy 🌐 enabled
- If you want direct access: Set proxy to 🌤️ DNS only

### 6.4 DNS Propagation

Wait 5-15 minutes for DNS to propagate. Test with:
```bash
ping tu-dominio.com
nslookup tu-dominio.com
```

---

## 🔒 Step 7: First-Time Administration

### Access the Admin Panel

1. Visit: `https://tu-dominio.com/admin`
2. The first time you'll need to set up the admin password

### Initial Password Setup

1. Click "Panel Admin" in the app header
2. Choose "Configurar Contraseña" (First-time setup)
3. Enter a secure password (min. 6 characters)
4. The system will encrypt it using PBKDF2-HMAC-SHA256 (120,000 iterations)
5. You'll be logged into the admin dashboard

### Admin Dashboard Features
- yt-dlp version check
- curl-cffi status (for TikTok/Cloudflare bypass)
- FFmpeg & Python status
- Extractor count
- Auto-update configuration
- Platform/extractor management
- Password change

---

## 🔧 Step 8: Firewall Configuration

### Allow Required Ports
```bash
# Allow HTTP/HTTPS (if using Cloudflare proxy)
sudo ufw allow 80/tcp
sudo ufw allow 443/tcp

# Allow application port (if accessing directly)
sudo ufw allow 8080/tcp

# Reload firewall
sudo ufw reload
sudo ufw enable
```

### Check Firewall Status
```bash
sudo ufw status
```

---

## 📊 Step 9: Monitoring & Maintenance

### View Logs
```bash
sudo journalctl -u vantus-umd -f
sudo tail -f /var/vantus/logs/umd.out.log
```

### Check Application Health
Visit: `https://tu-dominio.com/api/admin/auth/status`

### Auto-Update Configuration
In the admin panel, you can:
- Enable/disable auto-update
- Check for stable yt-dlp updates
- Force reinstallation

### Backup Strategy
- Regularly backup `/var/vantus/temp_downloads` (user downloads)
- Backup the `.env` file (contains password configuration)
- Consider backing up the entire `/opt/vantus/umd` directory

---

## ⚠️ Important Notes

### yt-dlp Updates
yt-dlp updates frequently to bypass platform changes. The app includes an auto-update feature in the admin panel. Recommend updating at least once weekly.

### FFmpeg Critical
FFmpeg is required for:
- Merging video + audio streams
- Extracting audio-only formats
- Embedding metadata and cover art
- Converting cover images to JPEG

### SSE Connections
The app uses Server-Sent Events (SSE) for real-time progress. Ensure:
- Firewall doesn't timeout SSE connections (keep-alive recommended)
- Network proxies don't interfere with SSE

### Download Directory
The default download directory is `/var/vantus/temp_downloads`. You can change this in the `.env` file or through the admin panel.

### Memory Considerations
- Large downloads consume memory
- Concurrent downloads multiply memory usage
- Monitor `free -h` on the VPS
- Consider adding swap space if < 4GB RAM

---

## 🧪 Testing Checklist

After setup, verify:

- [ ] Application starts successfully (`systemctl status`)
- [ ] Domain resolves to VPS IP (DNS propagation)
- [ ] HTTPS works via Cloudflare (`https://tu-dominio.com`)
- [ ] Can access admin panel (`https://tu-dominio.com/admin`)
- [ ] Video info extraction works (`POST /api/video/info`)
- [ ] Download initiation works (`POST /api/video/download`)
- [ ] Progress tracking works (SSE / polling)
- [ ] File download works (`GET /api/video/file/{taskId}`)
- [ ] Music search works (`GET /api/music/search?q=...`)
- [ ] Admin password setup completed

---

## 🆘 Troubleshooting Common Issues

### 1. "ffmpeg not found"
- Verify FFmpeg is installed: `ffmpeg -version`
- Check `VANTUS_FFMPEG` env variable is set correctly
- Ensure `ffmpeg` is in system PATH

### 2. "python not found" or yt-dlp errors
- Verify Python 3: `python3 --version`
- Verify yt-dlp: `python3 -m yt_dlp --version`
- Set `VANTUS_PYTHON` environment variable

### 3. 502 Bad Gateway (Cloudflare)
- Check if the Java app is running
- Verify the port mapping is correct
- Check Cloudflare proxy status (try DNS only if SSL issues)

### 4. SSE connection drops
- Check firewall timeout settings
- Ensure `Restart=always` in systemd service
- Monitor memory availability

### 5. 403 Forbidden on video downloads
- This is often a yt-dlp/CF issue
- Ensure curl-cffi is installed/updated
- Check admin panel curl-cffi status
- Use the admin panel to force updates

### 6. Admin panel won't open
- Verify the service is running
- Check logs for startup errors
- Ensure port 8080 is accessible

---

## 📝 Quick Reference Commands

```bash
# Check service
sudo systemctl status vantus-umd

# View logs
sudo journalctl -u vantus-umd -n 50 --no-pager

# Restart service
sudo systemctl restart vantus-umd

# Update yt-dlp (via admin panel or)
pip3 install -U yt-dlp

# Check Java version
java -version

# Check FFmpeg
ffmpeg -version

# Disk space
df -h

# Memory
free -h
```
