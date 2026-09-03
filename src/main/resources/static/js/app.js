/**
 * VANTUS UMD - Universal Media Downloader
 * Direct Browser Download & Real-Time Processing Engine
 */

document.addEventListener('DOMContentLoaded', () => {
    // State
    const state = {
        currentVideo: null,
        selectedFormat: {
            formatId: 'best',
            label: 'Mejor Calidad (MP4)',
            audioOnly: false,
            ext: 'mp4'
        },
        selectedAudioExt: 'mp3',
        activeTaskId: null,
        activeSse: null,
        lastCompletedFilename: null,
        recentDownloads: []
    };

    // DOM Elements
    const urlForm = document.getElementById('url-form');
    const urlInput = document.getElementById('video-url-input');
    const btnPaste = document.getElementById('btn-paste');
    const btnClear = document.getElementById('btn-clear');
    const btnAnalyze = document.getElementById('btn-analyze');
    const analyzeSpinner = document.getElementById('analyze-spinner');

    const loadingState = document.getElementById('analysis-loading-state');
    const resultsContainer = document.getElementById('video-results-container');
    const errorBanner = document.getElementById('analysis-error-banner');
    const errorText = document.getElementById('analysis-error-text');

    // Video Info Elements
    const thumbImg = document.getElementById('video-thumb-img');
    const durationBadge = document.getElementById('video-duration-badge');
    const platformBadge = document.getElementById('video-platform-badge');
    const titleHeading = document.getElementById('video-title-heading');
    const authorSpan = document.getElementById('video-author-span');
    const durationText = document.getElementById('video-duration-text');
    const originalLink = document.getElementById('video-original-link');

    // Tabs
    const tabBtns = document.querySelectorAll('.tab-btn');
    const tabContents = document.querySelectorAll('.tab-content');
    const quickGrid = document.getElementById('quick-options-grid');
    const videoGrid = document.getElementById('video-formats-grid');
    const audioGrid = document.getElementById('audio-formats-grid');
    const audioPills = document.querySelectorAll('.audio-pill');

    // Download Trigger
    const summaryFormatLabel = document.getElementById('summary-format-label');
    const btnStartDownload = document.getElementById('btn-start-download');

    // Progress Card Elements
    const progressCard = document.getElementById('download-progress-card');
    const progressHeadingTitle = document.getElementById('progress-heading-title');
    const progressStatusDetail = document.getElementById('progress-status-detail');
    const progressPercentBadge = document.getElementById('progress-percent-badge');
    const progressFillBar = document.getElementById('progress-fill-bar');
    const metricSpeed = document.getElementById('metric-speed');
    const metricEta = document.getElementById('metric-eta');
    const metricSize = document.getElementById('metric-size');
    const metricFilename = document.getElementById('metric-filename');

    const fileSavedBanner = document.getElementById('file-saved-location-banner');
    const savedExactPath = document.getElementById('saved-exact-path');
    const completedActionsRow = document.getElementById('completed-actions-row');
    const btnRedownload = document.getElementById('btn-redownload-file');
    const btnDownloadAnother = document.getElementById('btn-download-another');

    // History Elements
    const historySection = document.getElementById('history-section');
    const historyList = document.getElementById('history-items-list');

    // Event Listeners
    urlInput.addEventListener('input', () => {
        if (urlInput.value.trim().length > 0) {
            btnClear.classList.remove('hidden');
        } else {
            btnClear.classList.add('hidden');
        }
    });

    btnClear.addEventListener('click', () => {
        urlInput.value = '';
        btnClear.classList.add('hidden');
        if (errorBanner) errorBanner.classList.add('hidden');
        urlInput.focus();
    });

    btnPaste.addEventListener('click', async () => {
        try {
            const text = await navigator.clipboard.readText();
            if (text) {
                urlInput.value = text.trim();
                btnClear.classList.remove('hidden');
                triggerAnalysis();
            }
        } catch (e) {
            showToast('No se pudo acceder al portapapeles. Pega con Ctrl+V.', 'error');
        }
    });

    urlForm.addEventListener('submit', (e) => {
        e.preventDefault();
        triggerAnalysis();
    });

    // Tab Switching
    tabBtns.forEach(btn => {
        btn.addEventListener('click', () => {
            tabBtns.forEach(b => b.classList.remove('active'));
            tabContents.forEach(c => c.classList.remove('active'));

            btn.classList.add('active');
            const targetId = btn.getAttribute('data-tab');
            const targetContent = document.getElementById(targetId);
            if (targetContent) targetContent.classList.add('active');
        });
    });

    // Audio format pills
    audioPills.forEach(pill => {
        pill.addEventListener('click', () => {
            audioPills.forEach(p => p.classList.remove('active'));
            pill.classList.add('active');
            state.selectedAudioExt = pill.getAttribute('data-audio-ext');
            if (state.selectedFormat.audioOnly) {
                state.selectedFormat.ext = state.selectedAudioExt;
                updateSummaryBadge();
            }
        });
    });

    // Start Download Button
    btnStartDownload.addEventListener('click', () => {
        startDownloadProcess();
    });

    // Redownload button
    btnRedownload.addEventListener('click', () => {
        if (state.activeTaskId) {
            triggerBrowserDownload(state.activeTaskId, state.lastCompletedFilename);
        }
    });

    btnDownloadAnother.addEventListener('click', () => {
        progressCard.classList.add('hidden');
        urlInput.value = '';
        btnClear.classList.add('hidden');
        resultsContainer.classList.add('hidden');
        if (errorBanner) errorBanner.classList.add('hidden');
        window.scrollTo({ top: 0, behavior: 'smooth' });
        urlInput.focus();
    });

    // Trigger URL Analysis
    async function triggerAnalysis() {
        const url = urlInput.value.trim();
        if (!url) {
            showToast('Por favor pega un enlace de video.', 'error');
            urlInput.focus();
            return;
        }

        if (errorBanner) errorBanner.classList.add('hidden');
        setAnalyzingState(true);
        resultsContainer.classList.add('hidden');
        progressCard.classList.add('hidden');

        try {
            const res = await fetch('/api/video/info', {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({ url })
            });

            const data = await res.json();
            if (!res.ok || data.error) {
                let errorMsg = data.error || 'Error al obtener información del video';
                if (errorMsg.includes('ERROR:')) {
                    errorMsg = errorMsg.split('ERROR:').pop().trim();
                }

                if (errorMsg.includes('410') || errorMsg.includes('Gone')) {
                    errorMsg = 'El video ha sido eliminado o dado de baja de la plataforma original (Error 410: Gone).';
                } else if (errorMsg.includes('404') || errorMsg.includes('Not Found')) {
                    errorMsg = 'No se encontró ningún video en este enlace (Error 404: No encontrado).';
                } else if (errorMsg.includes('403') || errorMsg.includes('Forbidden')) {
                    errorMsg = 'Acceso restringido por la plataforma (Error 403: Prohibido).';
                } else if (errorMsg.includes('confirm your age') || errorMsg.includes('age-restricted')) {
                    errorMsg = 'Este video tiene restricción de edad y requiere inicio de sesión en la plataforma.';
                } else if (errorMsg.includes('Private video') || errorMsg.includes('is private')) {
                    errorMsg = 'Este video está marcado como privado por su autor.';
                } else if (errorMsg.includes('Video unavailable')) {
                    errorMsg = 'El video no está disponible actualmente en la plataforma.';
                }

                throw new Error(errorMsg);
            }

            state.currentVideo = data;
            renderVideoDetails(data);
            resultsContainer.classList.remove('hidden');
            resultsContainer.scrollIntoView({ behavior: 'smooth', block: 'start' });
            showToast('Información del video extraída correctamente.', 'success');
        } catch (err) {
            if (errorBanner && errorText) {
                errorText.textContent = err.message;
                errorBanner.classList.remove('hidden');
            }
            showToast(err.message, 'error');
        } finally {
            setAnalyzingState(false);
        }
    }

    function setAnalyzingState(loading) {
        if (loading) {
            btnAnalyze.disabled = true;
            analyzeSpinner.classList.remove('hidden');
            loadingState.classList.remove('hidden');
        } else {
            btnAnalyze.disabled = false;
            analyzeSpinner.classList.add('hidden');
            loadingState.classList.add('hidden');
        }
    }

    // Render Video Info and Formats
    function renderVideoDetails(data) {
        thumbImg.src = data.thumbnail || 'data:image/svg+xml;utf8,<svg xmlns="http://www.w3.org/2000/svg" width="300" height="200" fill="%231a1a2e"><rect width="100%" height="100%"/></svg>';
        durationBadge.textContent = data.durationFormatted || '--:--';
        durationText.textContent = data.durationFormatted || 'Duración desconocida';
        platformBadge.textContent = data.extractor || 'Web';
        titleHeading.textContent = data.title || 'Video sin título';
        authorSpan.textContent = data.uploader || 'Canal desconocido';
        originalLink.href = data.webpageUrl || urlInput.value;

        // Populate Quick Tab
        renderQuickFormats(data.quickOptions || []);
        // Populate Full Video Tab
        renderVideoFormats(data.videoFormats || []);
        // Populate Audio Tab
        renderAudioFormats(data.audioFormats || []);

        // Default selection: First Quick Option (Mejor Calidad)
        if (data.quickOptions && data.quickOptions.length > 0) {
            selectFormat(data.quickOptions[0].formatId, data.quickOptions[0].label, data.quickOptions[0].audioOnly, data.quickOptions[0].ext);
        }
    }

    function renderQuickFormats(options) {
        quickGrid.innerHTML = '';
        options.forEach((opt, idx) => {
            const card = document.createElement('div');
            card.className = `format-card ${idx === 0 ? 'selected' : ''}`;
            card.dataset.formatId = opt.formatId;
            card.dataset.label = opt.label;
            card.dataset.audioOnly = opt.audioOnly;
            card.dataset.ext = opt.ext;

            const badgeClass = opt.audioOnly ? 'badge-audio' : (idx === 0 ? 'badge-rec' : '');

            card.innerHTML = `
                <div class="format-header-row">
                    <span class="format-resolution">${opt.resolution}</span>
                    <span class="format-badge ${badgeClass}">${opt.badge || opt.ext.toUpperCase()}</span>
                </div>
                <div class="format-meta-row">
                    <span class="format-codec">${opt.ext.toUpperCase()}</span>
                    <span class="format-size">${opt.audioOnly ? 'Audio HQ' : 'Auto'}</span>
                </div>
                <div class="format-desc">${opt.description}</div>
            `;

            card.addEventListener('click', () => {
                selectFormat(opt.formatId, opt.label, opt.audioOnly, opt.ext);
            });

            quickGrid.appendChild(card);
        });
    }

    function renderVideoFormats(formats) {
        videoGrid.innerHTML = '';
        if (formats.length === 0) {
            videoGrid.innerHTML = '<p class="format-desc" style="grid-column: 1/-1; padding: 1rem;">No se encontraron streams de video individuales separados.</p>';
            return;
        }

        formats.forEach(f => {
            const card = document.createElement('div');
            card.className = 'format-card';
            card.dataset.formatId = f.formatId;
            const label = `${f.resolution} (${f.ext.toUpperCase()})`;
            card.dataset.label = label;
            card.dataset.audioOnly = false;
            card.dataset.ext = f.ext;

            const fpsLabel = f.fps && f.fps > 30 ? `${Math.round(f.fps)}fps` : '';
            const codecLabel = f.vcodec && f.vcodec !== 'none' ? f.vcodec.split('.')[0] : f.ext;

            card.innerHTML = `
                <div class="format-header-row">
                    <span class="format-resolution">${f.resolution}</span>
                    <span class="format-badge">${f.ext.toUpperCase()}</span>
                </div>
                <div class="format-meta-row">
                    <span class="format-codec">${codecLabel} ${fpsLabel}</span>
                    <span class="format-size">${f.filesizeFormatted || 'Auto'}</span>
                </div>
                <div class="format-desc">${f.formatNote || (f.type === 'video_audio' ? 'Video con audio integrado' : 'Video alta tasa de bits')}</div>
            `;

            card.addEventListener('click', () => {
                selectFormat(f.formatId, label, false, f.ext);
            });

            videoGrid.appendChild(card);
        });
    }

    function renderAudioFormats(formats) {
        audioGrid.innerHTML = '';
        const masterCard = document.createElement('div');
        masterCard.className = 'format-card';
        masterCard.dataset.formatId = 'mp3';
        masterCard.dataset.label = 'Mejor Calidad de Audio (' + state.selectedAudioExt.toUpperCase() + ')';
        masterCard.dataset.audioOnly = true;
        masterCard.dataset.ext = state.selectedAudioExt;
        masterCard.innerHTML = `
            <div class="format-header-row">
                <span class="format-resolution">Audio Master HQ</span>
                <span class="format-badge badge-audio">Recomendado</span>
            </div>
            <div class="format-meta-row">
                <span class="format-codec">Formato ${state.selectedAudioExt.toUpperCase()}</span>
                <span class="format-size">Mejor Bitrate</span>
            </div>
            <div class="format-desc">Extrae la pista de audio a la máxima calidad original disponible.</div>
        `;
        masterCard.addEventListener('click', () => {
            selectFormat('mp3', 'Mejor Calidad de Audio (' + state.selectedAudioExt.toUpperCase() + ')', true, state.selectedAudioExt);
        });
        audioGrid.appendChild(masterCard);

        formats.forEach(f => {
            const card = document.createElement('div');
            card.className = 'format-card';
            card.dataset.formatId = f.formatId;
            const label = `${f.resolution} (${f.ext.toUpperCase()})`;
            card.dataset.label = label;
            card.dataset.audioOnly = true;
            card.dataset.ext = f.ext;

            card.innerHTML = `
                <div class="format-header-row">
                    <span class="format-resolution">${f.resolution}</span>
                    <span class="format-badge badge-audio">${f.ext.toUpperCase()}</span>
                </div>
                <div class="format-meta-row">
                    <span class="format-codec">${f.acodec ? f.acodec.split('.')[0] : 'Audio'}</span>
                    <span class="format-size">${f.filesizeFormatted || 'Auto'}</span>
                </div>
                <div class="format-desc">Stream nativo de audio ${f.formatNote ? '(' + f.formatNote + ')' : ''}</div>
            `;

            card.addEventListener('click', () => {
                selectFormat(f.formatId, label, true, f.ext);
            });

            audioGrid.appendChild(card);
        });
    }

    function selectFormat(formatId, label, audioOnly, ext) {
        state.selectedFormat = {
            formatId: formatId,
            label: label,
            audioOnly: audioOnly,
            ext: ext
        };

        document.querySelectorAll('.format-card').forEach(card => {
            if (card.dataset.formatId === formatId) {
                card.classList.add('selected');
            } else {
                card.classList.remove('selected');
            }
        });

        updateSummaryBadge();
    }

    function updateSummaryBadge() {
        let label = state.selectedFormat.label;
        if (state.selectedFormat.audioOnly) {
            label = `Audio (${state.selectedAudioExt.toUpperCase()}) - ${state.selectedFormat.formatId}`;
        }
        summaryFormatLabel.textContent = label;
    }

    // Start Download Process
    async function startDownloadProcess() {
        if (!state.currentVideo) {
            showToast('Primero analiza un enlace válido.', 'error');
            return;
        }

        const payload = {
            url: state.currentVideo.webpageUrl || urlInput.value.trim(),
            formatId: state.selectedFormat.formatId,
            audioOnly: state.selectedFormat.audioOnly,
            audioFormat: state.selectedAudioExt
        };

        // Show Progress Card
        progressCard.classList.remove('hidden');
        completedActionsRow.classList.add('hidden');
        fileSavedBanner.classList.add('hidden');
        progressPercentBadge.textContent = '0%';
        progressFillBar.style.width = '0%';
        progressHeadingTitle.textContent = `Descargando: ${state.currentVideo.title}`;
        progressStatusDetail.textContent = 'Iniciando conexión con yt-dlp...';
        metricSpeed.textContent = 'Calculando...';
        metricEta.textContent = '--';
        metricSize.textContent = '--';
        metricFilename.textContent = 'Generando archivo...';
        progressCard.scrollIntoView({ behavior: 'smooth', block: 'center' });

        btnStartDownload.disabled = true;

        try {
            const res = await fetch('/api/video/download', {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify(payload)
            });

            const data = await res.json();
            if (!res.ok || data.error) {
                throw new Error(data.error || 'No se pudo iniciar el proceso de descarga');
            }

            state.activeTaskId = data.taskId;
            listenToProgress(data.taskId);
        } catch (err) {
            showToast(err.message, 'error');
            btnStartDownload.disabled = false;
        }
    }

    const completedTaskIds = new Set();

    // Connect to SSE Progress Stream
    function listenToProgress(taskId) {
        if (state.activeSse) {
            state.activeSse.close();
        }

        const sse = new EventSource(`/api/video/progress/${taskId}`);
        state.activeSse = sse;

        sse.addEventListener('progress', (e) => {
            try {
                const update = JSON.parse(e.data);
                handleProgressUpdate(update);
            } catch (err) {
                console.error('Error parsing progress event:', err);
            }
        });

        sse.onerror = () => {
            sse.close();
            state.activeSse = null;
            if (!completedTaskIds.has(taskId)) {
                startPolling(taskId);
            }
        };
    }

    function handleProgressUpdate(update) {
        if (!update) return;

        if (update.percent !== undefined && update.percent !== null) {
            const pct = Math.min(100, Math.max(0, Math.round(update.percent)));
            progressFillBar.style.width = `${pct}%`;
            progressPercentBadge.textContent = `${pct}%`;
        }

        if (update.speed) metricSpeed.textContent = update.speed;
        if (update.eta) metricEta.textContent = update.eta;
        if (update.totalSize) metricSize.textContent = update.totalSize;
        if (update.filename) metricFilename.textContent = update.filename;

        if (update.message) {
            progressStatusDetail.textContent = update.message;
        }

        if (update.status === 'COMPLETED') {
            onDownloadSuccess(update);
        } else if (update.status === 'ERROR') {
            onDownloadError(update);
        }
    }

    function startPolling(taskId) {
        if (completedTaskIds.has(taskId)) return;
        if (state.pollingInterval) clearInterval(state.pollingInterval);

        state.pollingInterval = setInterval(async () => {
            if (completedTaskIds.has(taskId)) {
                clearInterval(state.pollingInterval);
                state.pollingInterval = null;
                return;
            }

            try {
                const res = await fetch(`/api/video/progress-poll/${taskId}`);
                if (res.ok) {
                    const update = await res.json();
                    handleProgressUpdate(update);
                    if (update.status === 'COMPLETED' || update.status === 'ERROR') {
                        clearInterval(state.pollingInterval);
                        state.pollingInterval = null;
                    }
                }
            } catch (e) {
                clearInterval(state.pollingInterval);
                state.pollingInterval = null;
            }
        }, 800);
    }

    function onDownloadSuccess(update) {
        const taskId = update.taskId || state.activeTaskId;
        if (!taskId || completedTaskIds.has(taskId)) {
            return;
        }
        completedTaskIds.add(taskId);

        // Terminate any ongoing SSE or polling to prevent duplicate events
        if (state.activeSse) {
            state.activeSse.close();
            state.activeSse = null;
        }
        if (state.pollingInterval) {
            clearInterval(state.pollingInterval);
            state.pollingInterval = null;
        }

        btnStartDownload.disabled = false;
        progressHeadingTitle.textContent = 'Descarga Completada';
        progressStatusDetail.textContent = 'El archivo ha sido transferido a tu navegador.';
        progressFillBar.style.width = '100%';
        progressPercentBadge.textContent = '100%';
        state.lastCompletedFilename = update.filename || 'video.mp4';

        // Show download confirmation banner
        if (fileSavedBanner) {
            fileSavedBanner.classList.remove('hidden');
        }

        completedActionsRow.classList.remove('hidden');
        showToast('¡Descarga completada con éxito!', 'success');

        // Automatically trigger native browser download save dialog ONCE
        triggerBrowserDownload(taskId, state.lastCompletedFilename);

        addHistoryItem({
            taskId: taskId,
            title: update.filename || (state.currentVideo ? state.currentVideo.title : 'Video Descargado'),
            size: update.totalSize || 'Completado',
            time: new Date().toLocaleTimeString()
        });
    }

    function triggerBrowserDownload(taskId, filename) {
        if (!taskId) return;
        const a = document.createElement('a');
        a.href = `/api/video/file/${taskId}`;
        a.download = filename || 'video.mp4';
        document.body.appendChild(a);
        a.click();
        a.remove();
    }

    function onDownloadError(update) {
        btnStartDownload.disabled = false;
        progressHeadingTitle.textContent = 'Error en la Descarga';
        progressStatusDetail.textContent = update.error || 'Ocurrió un error inesperado al descargar.';
        showToast(update.error || 'Error en la descarga', 'error');
    }

    function addHistoryItem(item) {
        state.recentDownloads.unshift(item);
        historySection.classList.remove('hidden');

        const div = document.createElement('div');
        div.className = 'history-item';
        div.innerHTML = `
            <div class="history-item-details">
                <div class="history-item-icon">
                    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
                        <polyline points="20 6 9 17 4 12"></polyline>
                    </svg>
                </div>
                <div>
                    <div class="history-item-name">${item.title}</div>
                    <div class="history-item-meta">${item.size} &bull; ${item.time}</div>
                </div>
            </div>
            <button type="button" class="history-item-btn" title="Descargar nuevamente">
                Descargar
            </button>
        `;

        div.querySelector('.history-item-btn').addEventListener('click', () => {
            triggerBrowserDownload(item.taskId, item.title);
        });

        historyList.prepend(div);
    }

    // Toast Notifications (Pure SVGs, Zero Emojis)
    function showToast(message, type = 'info') {
        const container = document.getElementById('toast-container');
        const toast = document.createElement('div');
        toast.className = `toast toast-${type}`;
        
        let iconSvg = '';
        if (type === 'success') {
            iconSvg = '<svg viewBox="0 0 24 24" fill="none" stroke="#10b981" stroke-width="2.5" style="width:20px;height:20px"><polyline points="20 6 9 17 4 12"></polyline></svg>';
        } else if (type === 'error') {
            iconSvg = '<svg viewBox="0 0 24 24" fill="none" stroke="#ef4444" stroke-width="2.5" style="width:20px;height:20px"><circle cx="12" cy="12" r="10"></circle><line x1="12" y1="8" x2="12" y2="12"></line><line x1="12" y1="16" x2="12.01" y2="16"></line></svg>';
        } else {
            iconSvg = '<svg viewBox="0 0 24 24" fill="none" stroke="#38bdf8" stroke-width="2.5" style="width:20px;height:20px"><circle cx="12" cy="12" r="10"></circle><line x1="12" y1="16" x2="12.01" y2="16"></line></svg>';
        }

        toast.innerHTML = `
            ${iconSvg}
            <span>${message}</span>
        `;

        container.appendChild(toast);

        setTimeout(() => {
            toast.style.opacity = '0';
            toast.style.transform = 'translateY(10px)';
            setTimeout(() => toast.remove(), 300);
        }, 4000);
    }
});
