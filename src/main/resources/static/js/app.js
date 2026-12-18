/**
 * VANTUS UMD - Universal Media Downloader
 * Direct Browser Download, Theme Switcher (Google / B&N / Neon) & yt-dlp Admin Panel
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
        recentDownloads: [],
        theme: localStorage.getItem('vantus_theme') || 'google'
    };

    // Theme Elements
    const bootstrapCss = document.getElementById('bootstrap-css');
    const legacyNeonCss = document.getElementById('legacy-neon-css');
    const themeMetaColor = document.querySelector('meta[name="theme-color"]');
    const btnThemeToggle = document.getElementById('btn-theme-toggle');
    const themeMenu = document.getElementById('theme-menu');
    const currentThemeLabel = document.getElementById('current-theme-label');
    const themeOptions = document.querySelectorAll('[data-theme-choice]');

    const THEME_LABELS = {
        google: 'Estilo: Google',
        bw: 'Estilo: Blanco y Negro',
        neon: 'Estilo: VANTUS Neon'
    };

    function applyTheme(theme) {
        const validTheme = (theme === 'bw' || theme === 'neon') ? theme : 'google';
        state.theme = validTheme;
        localStorage.setItem('vantus_theme', validTheme);
        document.documentElement.setAttribute('data-theme', validTheme);

        if (bootstrapCss) bootstrapCss.disabled = (validTheme === 'neon');
        if (legacyNeonCss) legacyNeonCss.disabled = (validTheme !== 'neon');
        if (themeMetaColor) {
            themeMetaColor.setAttribute('content', validTheme === 'neon' ? '#090d16' : '#ffffff');
        }
        if (currentThemeLabel) {
            currentThemeLabel.textContent = THEME_LABELS[validTheme] || THEME_LABELS.google;
        }
        themeOptions.forEach(opt => {
            opt.classList.toggle('active', opt.getAttribute('data-theme-choice') === validTheme);
        });
    }

    applyTheme(state.theme);

    if (btnThemeToggle && themeMenu) {
        btnThemeToggle.addEventListener('click', (e) => {
            e.stopPropagation();
            themeMenu.classList.toggle('show');
        });
        themeOptions.forEach(opt => {
            opt.addEventListener('click', () => {
                applyTheme(opt.getAttribute('data-theme-choice'));
                themeMenu.classList.remove('show');
            });
        });
        document.addEventListener('click', (e) => {
            if (!themeMenu.contains(e.target) && e.target !== btnThemeToggle) {
                themeMenu.classList.remove('show');
            }
        });
    }

    // DOM Elements
    const modeBtnUrl = document.getElementById('mode-btn-url');
    const modeBtnMusic = document.getElementById('mode-btn-music');
    const modePanelUrl = document.getElementById('mode-panel-url');
    const modePanelMusic = document.getElementById('mode-panel-music');

    const urlForm = document.getElementById('url-form');
    const urlInput = document.getElementById('video-url-input');
    const btnPaste = document.getElementById('btn-paste');
    const btnClear = document.getElementById('btn-clear');
    const btnAnalyze = document.getElementById('btn-analyze');
    const analyzeSpinner = document.getElementById('analyze-spinner');

    const musicSearchForm = document.getElementById('music-search-form');
    const musicQueryInput = document.getElementById('music-query-input');
    const btnMusicSearch = document.getElementById('btn-music-search');
    const musicSearchSpinner = document.getElementById('music-search-spinner');
    const musicResultsSection = document.getElementById('music-results-section');
    const musicResultsHeading = document.getElementById('music-results-heading');
    const musicResultsList = document.getElementById('music-results-list');

    const loadingState = document.getElementById('analysis-loading-state');
    const loadingTitleText = document.getElementById('loading-title-text');
    const loadingSubtitleText = document.getElementById('loading-subtitle-text');
    const resultsContainer = document.getElementById('video-results-container');
    const errorBanner = document.getElementById('analysis-error-banner');
    const errorText = document.getElementById('analysis-error-text');
    const urlAudioEmbedMeta = document.getElementById('url-audio-embed-meta');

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

    function switchHeroMode(mode) {
        const isMusic = mode === 'music';
        if (modeBtnUrl) {
            modeBtnUrl.classList.toggle('active', !isMusic);
            modeBtnUrl.setAttribute('aria-selected', String(!isMusic));
        }
        if (modeBtnMusic) {
            modeBtnMusic.classList.toggle('active', isMusic);
            modeBtnMusic.setAttribute('aria-selected', String(isMusic));
        }
        if (modePanelUrl) modePanelUrl.classList.toggle('hidden', isMusic);
        if (modePanelMusic) modePanelMusic.classList.toggle('hidden', !isMusic);
        if (errorBanner) errorBanner.classList.add('hidden');
        if (isMusic) {
            if (resultsContainer) resultsContainer.classList.add('hidden');
            if (musicQueryInput) musicQueryInput.focus();
        } else {
            if (musicResultsSection) musicResultsSection.classList.add('hidden');
            if (urlInput) urlInput.focus();
        }
    }

    if (modeBtnUrl) modeBtnUrl.addEventListener('click', () => switchHeroMode('url'));
    if (modeBtnMusic) modeBtnMusic.addEventListener('click', () => switchHeroMode('music'));

    if (musicSearchForm) {
        musicSearchForm.addEventListener('submit', (e) => {
            e.preventDefault();
            triggerMusicSearch();
        });
    }

    async function triggerMusicSearch() {
        const query = musicQueryInput ? musicQueryInput.value.trim() : '';
        if (!query) {
            showToast('Escribe el nombre de una canción o artista.', 'error');
            if (musicQueryInput) musicQueryInput.focus();
            return;
        }

        if (errorBanner) errorBanner.classList.add('hidden');
        if (resultsContainer) resultsContainer.classList.add('hidden');
        if (musicResultsSection) musicResultsSection.classList.add('hidden');
        if (progressCard) progressCard.classList.add('hidden');
        setMusicSearchingState(true);

        try {
            const res = await fetch(`/api/music/search?q=${encodeURIComponent(query)}`);
            const data = await res.json();
            if (!res.ok || data.error) {
                throw new Error(data.error || 'No se pudieron buscar canciones.');
            }
            const items = Array.isArray(data.results) ? data.results : [];
            renderMusicSearchResults(items, data.query || query);
            if (items.length === 0) {
                showToast('No se encontraron canciones para esa búsqueda.', 'info');
            } else {
                showToast(`Se encontraron ${items.length} resultado(s).`, 'success');
            }
        } catch (err) {
            if (errorBanner && errorText) {
                errorText.textContent = err.message;
                errorBanner.classList.remove('hidden');
            }
            showToast(err.message, 'error');
        } finally {
            setMusicSearchingState(false);
        }
    }

    function setMusicSearchingState(loading) {
        if (btnMusicSearch) btnMusicSearch.disabled = loading;
        if (musicSearchSpinner) musicSearchSpinner.classList.toggle('hidden', !loading);
        if (loadingTitleText) {
            loadingTitleText.textContent = loading
                ? 'Buscando canciones y metadatos (carátula, artista, álbum)...'
                : 'Extrayendo calidades disponibles con yt-dlp...';
        }
        if (loadingSubtitleText) {
            loadingSubtitleText.textContent = loading
                ? 'Consultando catálogo musical y coincidencias de audio en alta calidad.'
                : 'Analizando streams de video, pistas de audio y formatos del enlace.';
        }
        if (loadingState) loadingState.classList.toggle('hidden', !loading);
    }

    function renderMusicSearchResults(items, query) {
        if (!musicResultsSection || !musicResultsList) return;
        musicResultsList.innerHTML = '';
        if (musicResultsHeading) {
            musicResultsHeading.textContent = `Resultados para "${query}" (${items.length})`;
        }

        if (items.length === 0) {
            musicResultsList.innerHTML = '<p class="umd-stat-sub mb-0">No se encontraron coincidencias. Prueba agregando el artista y el nombre de la canción.</p>';
            musicResultsSection.classList.remove('hidden');
            return;
        }

        items.forEach((track, idx) => {
            const card = document.createElement('div');
            card.className = 'umd-music-card';
            const fallbackThumb = 'data:image/svg+xml;utf8,<svg xmlns="http://www.w3.org/2000/svg" width="120" height="120" fill="%231f2937"><rect width="100%" height="100%"/></svg>';
            const coverSrc = track.coverUrl || fallbackThumb;
            const metaParts = [track.album, track.year, track.genre].filter(Boolean).join(' • ');

            card.innerHTML = `
                <div class="umd-music-row">
                    <div class="umd-music-main">
                        <div class="umd-music-cover-wrap">
                            <img src="${escapeHtml(coverSrc)}" alt="${escapeHtml(track.title)}" class="umd-music-cover">
                            <span class="umd-music-duration">${escapeHtml(track.durationFormatted || '--:--')}</span>
                        </div>
                        <div class="umd-music-info">
                            <div class="umd-music-title">${escapeHtml(track.title)}</div>
                            <div class="umd-music-artist">${escapeHtml(track.artist)}</div>
                            <div class="umd-music-meta">
                                ${metaParts ? `<span>${escapeHtml(metaParts)}</span>` : ''}
                                <span class="umd-music-badge ${track.metadataMatched ? 'umd-music-badge-matched' : ''}">${escapeHtml(track.sourceLabel || 'Audio')}</span>
                            </div>
                        </div>
                    </div>
                    <div class="umd-music-actions">
                        <select class="umd-music-fmt-select" aria-label="Formato de audio">
                            <option value="mp3" selected>MP3</option>
                            <option value="m4a">M4A</option>
                            <option value="flac">FLAC</option>
                        </select>
                        <button type="button" class="btn btn-outline-secondary btn-sm btn-music-edit-tags">Editar Tags</button>
                        <button type="button" class="btn btn-outline-primary btn-sm btn-music-analyze" title="Ver opciones de video o calidades">Video</button>
                        <button type="button" class="btn btn-primary btn-sm btn-music-download">Descargar</button>
                    </div>
                </div>
                <div class="umd-music-tag-editor hidden">
                    <div class="umd-music-tag-field">
                        <label>Título</label>
                        <input type="text" class="form-control form-control-sm umd-admin-input tag-in-title" value="${escapeHtml(track.title || '')}">
                    </div>
                    <div class="umd-music-tag-field">
                        <label>Artista</label>
                        <input type="text" class="form-control form-control-sm umd-admin-input tag-in-artist" value="${escapeHtml(track.artist || '')}">
                    </div>
                    <div class="umd-music-tag-field">
                        <label>Álbum</label>
                        <input type="text" class="form-control form-control-sm umd-admin-input tag-in-album" value="${escapeHtml(track.album || '')}">
                    </div>
                    <div class="umd-music-tag-field">
                        <label>Año</label>
                        <input type="text" class="form-control form-control-sm umd-admin-input tag-in-year" value="${escapeHtml(track.year || '')}">
                    </div>
                    <div class="umd-music-tag-field">
                        <label>Género</label>
                        <input type="text" class="form-control form-control-sm umd-admin-input tag-in-genre" value="${escapeHtml(track.genre || '')}">
                    </div>
                </div>
            `;

            const editorEl = card.querySelector('.umd-music-tag-editor');
            const fmtSelect = card.querySelector('.umd-music-fmt-select');
            const btnEditTags = card.querySelector('.btn-music-edit-tags');
            const btnDownloadTrack = card.querySelector('.btn-music-download');
            const btnAnalyzeVideo = card.querySelector('.btn-music-analyze');

            btnEditTags.addEventListener('click', () => {
                editorEl.classList.toggle('hidden');
            });

            btnAnalyzeVideo.addEventListener('click', () => {
                if (!track.youtubeUrl || track.youtubeUrl.startsWith('ytsearch1:')) {
                    showToast('Este resultado usa auto-búsqueda de audio directa.', 'info');
                    return;
                }
                switchHeroMode('url');
                urlInput.value = track.youtubeUrl;
                btnClear.classList.remove('hidden');
                triggerAnalysis();
            });

            btnDownloadTrack.addEventListener('click', () => {
                const audioFormat = fmtSelect ? fmtSelect.value : 'mp3';
                const customTitle = card.querySelector('.tag-in-title').value.trim() || track.title;
                const customArtist = card.querySelector('.tag-in-artist').value.trim() || track.artist;
                const customAlbum = card.querySelector('.tag-in-album').value.trim();
                const customYear = card.querySelector('.tag-in-year').value.trim();
                const customGenre = card.querySelector('.tag-in-genre').value.trim();

                const displayTitle = customArtist ? `${customArtist} - ${customTitle}` : customTitle;
                executeDownloadRequest({
                    url: track.youtubeUrl,
                    formatId: audioFormat,
                    audioOnly: true,
                    audioFormat: audioFormat,
                    embedMetadata: true,
                    trackTitle: customTitle,
                    artist: customArtist,
                    album: customAlbum,
                    year: customYear,
                    genre: customGenre,
                    coverUrl: track.coverUrl || ''
                }, displayTitle);
            });

            musicResultsList.appendChild(card);
        });

        musicResultsSection.classList.remove('hidden');
        musicResultsSection.scrollIntoView({ behavior: 'smooth', block: 'start' });
    }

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
        if (loadingTitleText) {
            loadingTitleText.textContent = 'Extrayendo calidades disponibles con yt-dlp...';
        }
        if (loadingSubtitleText) {
            loadingSubtitleText.textContent = 'Analizando streams de video, pistas de audio y formatos del enlace.';
        }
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

        renderQuickFormats(data.quickOptions || []);
        renderVideoFormats(data.videoFormats || []);
        renderAudioFormats(data.audioFormats || []);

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

        const embedMeta = Boolean(state.selectedFormat.audioOnly && (!urlAudioEmbedMeta || urlAudioEmbedMeta.checked));
        const payload = {
            url: state.currentVideo.webpageUrl || urlInput.value.trim(),
            formatId: state.selectedFormat.formatId,
            audioOnly: state.selectedFormat.audioOnly,
            audioFormat: state.selectedAudioExt,
            embedMetadata: embedMeta,
            trackTitle: embedMeta ? (state.currentVideo.title || '') : '',
            artist: embedMeta ? (state.currentVideo.uploader || '') : '',
            coverUrl: embedMeta ? (state.currentVideo.thumbnail || '') : ''
        };

        await executeDownloadRequest(payload, state.currentVideo.title);
    }

    async function executeDownloadRequest(payload, displayTitle) {
        state.currentVideo = state.currentVideo || { title: displayTitle };
        if (displayTitle) {
            state.currentVideo.title = displayTitle;
        }

        progressCard.classList.remove('hidden');
        completedActionsRow.classList.add('hidden');
        fileSavedBanner.classList.add('hidden');
        progressPercentBadge.textContent = '0%';
        progressFillBar.style.width = '0%';
        progressHeadingTitle.textContent = `Descargando: ${displayTitle || 'Archivo'}`;
        progressStatusDetail.textContent = 'Iniciando conexión con yt-dlp...';
        metricSpeed.textContent = 'Calculando...';
        metricEta.textContent = '--';
        metricSize.textContent = '--';
        metricFilename.textContent = 'Generando archivo...';
        progressCard.scrollIntoView({ behavior: 'smooth', block: 'center' });

        if (btnStartDownload) btnStartDownload.disabled = true;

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
            if (btnStartDownload) btnStartDownload.disabled = false;
        }
    }

    const completedTaskIds = new Set();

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

        if (fileSavedBanner) {
            fileSavedBanner.classList.remove('hidden');
        }

        completedActionsRow.classList.remove('hidden');
        showToast('¡Descarga completada con éxito!', 'success');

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
                    <div class="history-item-name">${escapeHtml(item.title)}</div>
                    <div class="history-item-meta">${escapeHtml(item.size)} &bull; ${escapeHtml(item.time)}</div>
                </div>
            </div>
            <button type="button" class="btn btn-outline-secondary btn-sm history-item-btn" title="Descargar nuevamente">
                Descargar
            </button>
        `;

        div.querySelector('.history-item-btn').addEventListener('click', () => {
            triggerBrowserDownload(item.taskId, item.title);
        });

        historyList.prepend(div);
    }

    // =========================================================================
    // ADMIN PANEL: Encrypted Auth Gate + yt-dlp Monitor & Updater
    // =========================================================================
    const ADMIN_TOKEN_KEY = 'vantus_admin_token';
    const adminModal = document.getElementById('admin-modal');
    const btnOpenAdmin = document.getElementById('btn-open-admin');
    const btnViewSites = document.getElementById('btn-view-sites');
    const btnAdminClose = document.getElementById('btn-admin-close');
    const btnAdminRefresh = document.getElementById('btn-admin-refresh');
    const btnAdminLogout = document.getElementById('btn-admin-logout');
    const adminStatusDot = document.getElementById('admin-status-dot');

    // Auth gate elements
    const adminAuthGate = document.getElementById('admin-auth-gate');
    const adminAuthHeading = document.getElementById('admin-auth-heading');
    const adminAuthDesc = document.getElementById('admin-auth-desc');
    const adminAuthError = document.getElementById('admin-auth-error');
    const adminAuthErrorText = document.getElementById('admin-auth-error-text');
    const adminSetupForm = document.getElementById('admin-setup-form');
    const adminSetupPass = document.getElementById('admin-setup-pass');
    const adminSetupConfirm = document.getElementById('admin-setup-confirm');
    const adminLoginForm = document.getElementById('admin-login-form');
    const adminLoginPass = document.getElementById('admin-login-pass');
    const adminDashboardContent = document.getElementById('admin-dashboard-content');

    // Change password elements
    const adminChangePassForm = document.getElementById('admin-change-pass-form');
    const adminCurPass = document.getElementById('admin-cur-pass');
    const adminNewPass = document.getElementById('admin-new-pass');
    const adminNewPassConfirm = document.getElementById('admin-new-pass-confirm');
    const adminChangePassMsg = document.getElementById('admin-change-pass-msg');

    const adminYtDlpVersion = document.getElementById('admin-ytdlp-version');
    const adminYtDlpLatest = document.getElementById('admin-ytdlp-latest');
    const adminCurlStatus = document.getElementById('admin-curl-status');
    const adminFfmpegStatus = document.getElementById('admin-ffmpeg-status');
    const adminPythonVersion = document.getElementById('admin-python-version');
    const adminExtractorCount = document.getElementById('admin-extractor-count');
    const adminActiveDownloads = document.getElementById('admin-active-downloads');
    const adminCronSchedule = document.getElementById('admin-cron-schedule');
    const adminAutoUpdateToggle = document.getElementById('admin-autoupdate-toggle');
    const btnAdminUpdate = document.getElementById('btn-admin-update');
    const btnAdminForceUpdate = document.getElementById('btn-admin-force-update');
    const adminLastCheck = document.getElementById('admin-last-check');
    const adminLastUpdate = document.getElementById('admin-last-update');
    const adminUpdateStatus = document.getElementById('admin-update-status');
    const adminUpdateMessage = document.getElementById('admin-update-message');
    const adminLogsBox = document.getElementById('admin-logs-box');
    const adminPlatformsGrid = document.getElementById('admin-platforms-grid');
    const adminExtractorSearch = document.getElementById('admin-extractor-search');
    const adminExtractorsList = document.getElementById('admin-extractors-list');
    const adminExtractorsMatchCount = document.getElementById('admin-extractors-match-count');
    const adminTestUrlInput = document.getElementById('admin-test-url-input');
    const btnAdminTestUrl = document.getElementById('btn-admin-test-url');
    const adminTestUrlResult = document.getElementById('admin-test-url-result');

    let extractorSearchTimer = null;

    function getAdminToken() {
        return sessionStorage.getItem(ADMIN_TOKEN_KEY) || '';
    }

    function setAdminToken(token) {
        if (token) {
            sessionStorage.setItem(ADMIN_TOKEN_KEY, token);
        } else {
            sessionStorage.removeItem(ADMIN_TOKEN_KEY);
        }
    }

    function adminFetch(url, options = {}) {
        const headers = Object.assign({}, options.headers || {});
        const token = getAdminToken();
        if (token) {
            headers['X-Admin-Token'] = token;
        }
        return fetch(url, Object.assign({}, options, { headers }));
    }

    function showAuthError(msg) {
        if (!adminAuthError || !adminAuthErrorText) return;
        if (msg) {
            adminAuthErrorText.textContent = msg;
            adminAuthError.classList.remove('hidden');
        } else {
            adminAuthError.classList.add('hidden');
        }
    }

    function setAdminView(mode) {
        // mode: 'setup' | 'login' | 'dashboard'
        const isDash = mode === 'dashboard';
        if (adminAuthGate) adminAuthGate.classList.toggle('hidden', isDash);
        if (adminDashboardContent) adminDashboardContent.classList.toggle('hidden', !isDash);
        if (btnAdminRefresh) btnAdminRefresh.classList.toggle('hidden', !isDash);
        if (btnAdminLogout) btnAdminLogout.classList.toggle('hidden', !isDash);

        if (mode === 'setup') {
            if (adminAuthHeading) adminAuthHeading.textContent = 'Configurar Contraseña de Administrador';
            if (adminAuthDesc) adminAuthDesc.textContent = 'Es la primera vez que abres el panel. Crea una contraseña; se almacenará cifrada con PBKDF2-HMAC-SHA256.';
            if (adminSetupForm) adminSetupForm.classList.remove('hidden');
            if (adminLoginForm) adminLoginForm.classList.add('hidden');
            if (adminSetupPass) adminSetupPass.focus();
        } else if (mode === 'login') {
            if (adminAuthHeading) adminAuthHeading.textContent = 'Panel Admin Protegido';
            if (adminAuthDesc) adminAuthDesc.textContent = 'Ingresa tu contraseña de administrador para gestionar yt-dlp y los sitios disponibles.';
            if (adminSetupForm) adminSetupForm.classList.add('hidden');
            if (adminLoginForm) adminLoginForm.classList.remove('hidden');
            if (adminLoginPass) adminLoginPass.focus();
        }
    }

    async function openAdminModal() {
        if (!adminModal) return;
        adminModal.classList.remove('hidden');
        showAuthError('');

        try {
            const res = await adminFetch('/api/admin/auth/status');
            const auth = await res.json();
            if (auth.authenticated) {
                setAdminView('dashboard');
                loadAdminStatus(true);
                loadExtractors('');
            } else if (!auth.configured) {
                setAdminToken('');
                setAdminView('setup');
            } else {
                setAdminToken('');
                setAdminView('login');
            }
        } catch (e) {
            setAdminView('login');
            showAuthError('No se pudo verificar el estado de autenticación.');
        }
    }

    function closeAdminModal() {
        if (adminModal) adminModal.classList.add('hidden');
    }

    if (btnOpenAdmin) btnOpenAdmin.addEventListener('click', openAdminModal);
    if (btnViewSites) btnViewSites.addEventListener('click', openAdminModal);
    if (btnAdminClose) btnAdminClose.addEventListener('click', closeAdminModal);
    if (adminModal) {
        adminModal.addEventListener('click', (e) => {
            if (e.target === adminModal) closeAdminModal();
        });
    }
    document.addEventListener('keydown', (e) => {
        if (e.key === 'Escape' && adminModal && !adminModal.classList.contains('hidden')) {
            closeAdminModal();
        }
    });

    if (adminSetupForm) {
        adminSetupForm.addEventListener('submit', async (e) => {
            e.preventDefault();
            showAuthError('');
            const password = adminSetupPass ? adminSetupPass.value : '';
            const confirmPassword = adminSetupConfirm ? adminSetupConfirm.value : '';
            try {
                const res = await fetch('/api/admin/auth/setup', {
                    method: 'POST',
                    headers: { 'Content-Type': 'application/json' },
                    body: JSON.stringify({ password, confirmPassword })
                });
                const data = await res.json();
                if (!res.ok || !data.ok) {
                    showAuthError(data.error || 'No se pudo configurar la contraseña.');
                    return;
                }
                setAdminToken(data.token);
                if (adminSetupPass) adminSetupPass.value = '';
                if (adminSetupConfirm) adminSetupConfirm.value = '';
                setAdminView('dashboard');
                showToast(data.message || 'Contraseña cifrada guardada.', 'success');
                loadAdminStatus(true);
                loadExtractors('');
            } catch (err) {
                showAuthError('Error de conexión con el servidor.');
            }
        });
    }

    if (adminLoginForm) {
        adminLoginForm.addEventListener('submit', async (e) => {
            e.preventDefault();
            showAuthError('');
            const password = adminLoginPass ? adminLoginPass.value : '';
            try {
                const res = await fetch('/api/admin/auth/login', {
                    method: 'POST',
                    headers: { 'Content-Type': 'application/json' },
                    body: JSON.stringify({ password })
                });
                const data = await res.json();
                if (!res.ok || !data.ok) {
                    showAuthError(data.error || 'Contraseña incorrecta.');
                    return;
                }
                setAdminToken(data.token);
                if (adminLoginPass) adminLoginPass.value = '';
                setAdminView('dashboard');
                showToast('Sesión iniciada en el panel admin.', 'success');
                loadAdminStatus(true);
                loadExtractors('');
            } catch (err) {
                showAuthError('Error de conexión con el servidor.');
            }
        });
    }

    if (btnAdminLogout) {
        btnAdminLogout.addEventListener('click', async () => {
            try {
                await adminFetch('/api/admin/auth/logout', { method: 'POST' });
            } catch (ignored) {}
            setAdminToken('');
            showAuthError('');
            setAdminView('login');
            showToast('Sesión de administrador cerrada.', 'info');
        });
    }

    if (adminChangePassForm) {
        adminChangePassForm.addEventListener('submit', async (e) => {
            e.preventDefault();
            if (adminChangePassMsg) adminChangePassMsg.textContent = '';
            try {
                const res = await adminFetch('/api/admin/auth/change-password', {
                    method: 'POST',
                    headers: { 'Content-Type': 'application/json' },
                    body: JSON.stringify({
                        currentPassword: adminCurPass ? adminCurPass.value : '',
                        newPassword: adminNewPass ? adminNewPass.value : '',
                        confirmPassword: adminNewPassConfirm ? adminNewPassConfirm.value : ''
                    })
                });
                const data = await res.json();
                if (res.status === 401 && data.unauthorized) {
                    setAdminToken('');
                    setAdminView('login');
                    showAuthError(data.error);
                    return;
                }
                if (!res.ok || !data.ok) {
                    if (adminChangePassMsg) adminChangePassMsg.textContent = data.error || 'No se pudo cambiar la contraseña.';
                    showToast(data.error || 'No se pudo cambiar la contraseña.', 'error');
                    return;
                }
                if (data.token) setAdminToken(data.token);
                if (adminCurPass) adminCurPass.value = '';
                if (adminNewPass) adminNewPass.value = '';
                if (adminNewPassConfirm) adminNewPassConfirm.value = '';
                if (adminChangePassMsg) adminChangePassMsg.textContent = data.message || 'Contraseña actualizada.';
                showToast('Contraseña actualizada y cifrada correctamente.', 'success');
            } catch (err) {
                if (adminChangePassMsg) adminChangePassMsg.textContent = 'Error de conexión.';
            }
        });
    }

    if (btnAdminRefresh) {
        btnAdminRefresh.addEventListener('click', () => {
            loadAdminStatus(true);
            loadExtractors(adminExtractorSearch ? adminExtractorSearch.value : '', true);
        });
    }

    if (adminAutoUpdateToggle) {
        adminAutoUpdateToggle.addEventListener('change', async () => {
            try {
                const res = await adminFetch('/api/admin/auto-update', {
                    method: 'POST',
                    headers: { 'Content-Type': 'application/json' },
                    body: JSON.stringify({ enabled: adminAutoUpdateToggle.checked })
                });
                if (res.status === 401) {
                    setAdminToken('');
                    setAdminView('login');
                    return;
                }
                if (res.ok) {
                    showToast(`Auto-actualización ${adminAutoUpdateToggle.checked ? 'activada' : 'desactivada'}.`, 'info');
                    loadAdminStatus(false);
                }
            } catch (e) {
                showToast('No se pudo cambiar la configuración del cron.', 'error');
            }
        });
    }

    async function runAdminUpdate(force) {
        if (btnAdminUpdate) btnAdminUpdate.disabled = true;
        if (btnAdminForceUpdate) btnAdminForceUpdate.disabled = true;
        if (adminUpdateMessage) adminUpdateMessage.textContent = 'Actualizando yt-dlp y curl-cffi con pip... esto puede tardar unos segundos.';
        try {
            const res = await adminFetch(`/api/admin/update?force=${force ? 'true' : 'false'}`, { method: 'POST' });
            if (res.status === 401) {
                setAdminToken('');
                setAdminView('login');
                return;
            }
            const data = await res.json();
            if (data.started === false) {
                showToast(data.message || 'Ya hay una verificación o actualización en curso.', 'info');
                loadAdminStatus(false);
                return;
            }
            renderAdminStatus(data);
            loadExtractors(adminExtractorSearch ? adminExtractorSearch.value : '', true);
            showToast(data.lastUpdateMessage || 'Proceso de actualización finalizado.', data.lastUpdateStatus === 'ERROR' ? 'error' : 'success');
        } catch (e) {
            showToast('Error al ejecutar actualización de yt-dlp.', 'error');
        } finally {
            if (btnAdminUpdate) btnAdminUpdate.disabled = false;
            if (btnAdminForceUpdate) btnAdminForceUpdate.disabled = false;
        }
    }

    if (btnAdminUpdate) btnAdminUpdate.addEventListener('click', () => runAdminUpdate(false));
    if (btnAdminForceUpdate) btnAdminForceUpdate.addEventListener('click', () => runAdminUpdate(true));

    if (adminExtractorSearch) {
        adminExtractorSearch.addEventListener('input', () => {
            clearTimeout(extractorSearchTimer);
            extractorSearchTimer = setTimeout(() => {
                loadExtractors(adminExtractorSearch.value, false);
            }, 220);
        });
    }

    if (btnAdminTestUrl) {
        btnAdminTestUrl.addEventListener('click', async () => {
            const testUrl = adminTestUrlInput ? adminTestUrlInput.value.trim() : '';
            if (!testUrl) {
                showToast('Ingresa una URL para probar.', 'error');
                return;
            }
            btnAdminTestUrl.disabled = true;
            if (adminTestUrlResult) adminTestUrlResult.textContent = 'Probando extracción en vivo...';
            try {
                const res = await adminFetch('/api/admin/test-url', {
                    method: 'POST',
                    headers: { 'Content-Type': 'application/json' },
                    body: JSON.stringify({ url: testUrl })
                });
                if (res.status === 401) {
                    setAdminToken('');
                    setAdminView('login');
                    return;
                }
                const data = await res.json();
                if (data.ok) {
                    adminTestUrlResult.innerHTML = `<span class="badge text-bg-success umd-badge-ok">DISPONIBLE</span> Extractor: <strong>${escapeHtml(data.extractor)}</strong> &bull; Título: ${escapeHtml(data.title)} &bull; Formatos: ${data.formatsCount} (${data.elapsedMs} ms)`;
                } else {
                    adminTestUrlResult.innerHTML = `<span class="badge text-bg-danger umd-badge-err">FALLÓ</span> ${escapeHtml(data.error || 'No se pudo extraer.')} (${data.elapsedMs || 0} ms)`;
                }
            } catch (e) {
                if (adminTestUrlResult) adminTestUrlResult.textContent = 'Error de conexión con el servidor.';
            } finally {
                btnAdminTestUrl.disabled = false;
            }
        });
    }

    if (adminTestUrlInput && btnAdminTestUrl) {
        adminTestUrlInput.addEventListener('keydown', (e) => {
            if (e.key === 'Enter') {
                e.preventDefault();
                btnAdminTestUrl.click();
            }
        });
    }

    async function loadAdminStatus(refresh) {
        try {
            const res = await adminFetch(`/api/admin/status?refresh=${refresh ? 'true' : 'false'}`);
            if (res.status === 401) {
                setAdminToken('');
                setAdminView('login');
                return;
            }
            if (!res.ok) return;
            const data = await res.json();
            renderAdminStatus(data);
        } catch (ignored) {}
    }

    async function loadPublicHealthBadge() {
        try {
            const res = await fetch('/api/admin/auth/badge');
            if (!res.ok) return;
            const data = await res.json();
            if (adminStatusDot) {
                adminStatusDot.classList.remove('warn', 'err');
                if (!data.ytDlpInstalled) adminStatusDot.classList.add('err');
                else if (data.updateAvailable || !data.curlCffiInstalled) adminStatusDot.classList.add('warn');
            }
        } catch (ignored) {}
    }

    function renderAdminStatus(data) {
        if (!data) return;
        if (adminStatusDot) {
            adminStatusDot.classList.remove('warn', 'err');
            if (!data.ytDlpInstalled) adminStatusDot.classList.add('err');
            else if (data.updateAvailable || !data.curlCffiInstalled) adminStatusDot.classList.add('warn');
        }

        if (adminYtDlpVersion) adminYtDlpVersion.textContent = data.ytDlpVersion || '--';
        if (adminYtDlpLatest) {
            const badge = data.updateAvailable ? ' (Nueva versión disponible)' : ' (Al día)';
            adminYtDlpLatest.textContent = `Última estable PyPI: ${data.latestStableVersion || '--'}${data.latestStableVersion && data.latestStableVersion !== 'Desconocida' ? badge : ''}`;
        }
        if (adminCurlStatus) {
            adminCurlStatus.textContent = data.curlCffiInstalled ? `Activo (${data.curlCffiVersion})` : 'No instalado';
        }
        if (adminFfmpegStatus) {
            adminFfmpegStatus.textContent = data.ffmpegAvailable ? 'Disponible' : 'No detectado';
        }
        if (adminPythonVersion) adminPythonVersion.textContent = data.pythonVersion || '--';
        if (adminExtractorCount) adminExtractorCount.textContent = `${data.extractorCount || 0} extractores`;
        if (adminActiveDownloads) adminActiveDownloads.textContent = `Descargas activas: ${data.activeDownloads || 0}`;
        if (adminCronSchedule) adminCronSchedule.textContent = `Programación: ${data.cronSchedule || '--'}`;
        if (adminAutoUpdateToggle) adminAutoUpdateToggle.checked = !!data.autoUpdateEnabled;
        if (adminLastCheck) adminLastCheck.textContent = data.lastCheckTime || '--';
        if (adminLastUpdate) adminLastUpdate.textContent = data.lastUpdateTime || '--';
        if (adminUpdateStatus) adminUpdateStatus.textContent = data.lastUpdateStatus || '--';
        if (adminUpdateMessage) adminUpdateMessage.textContent = data.lastUpdateMessage || '';

        if (adminLogsBox) {
            const logs = Array.isArray(data.logs) && data.logs.length > 0 ? data.logs.join('\n') : 'Sin registros todavía.';
            adminLogsBox.textContent = logs;
        }

        if (adminPlatformsGrid && Array.isArray(data.platforms)) {
            adminPlatformsGrid.innerHTML = '';
            data.platforms.forEach(p => {
                const div = document.createElement('div');
                div.className = 'umd-platform-item';
                let badgeClass = 'text-bg-success umd-badge-ok';
                let statusText = 'Disponible';
                if (p.status === 'REQUIERE_CURL_CFFI') {
                    badgeClass = 'text-bg-warning umd-badge-warn';
                    statusText = 'Falta curl-cffi';
                } else if (p.status !== 'DISPONIBLE') {
                    badgeClass = 'text-bg-danger umd-badge-err';
                    statusText = 'No disponible';
                }
                div.innerHTML = `
                    <div class="d-flex justify-content-between align-items-center gap-1">
                        <strong style="font-size:0.88rem;">${escapeHtml(p.name)}</strong>
                        <span class="badge ${badgeClass}">${statusText}</span>
                    </div>
                    <small class="umd-stat-sub" style="margin-top:0;">${p.extractorsFound} extractor(es) &bull; ${escapeHtml(p.note)}</small>
                `;
                adminPlatformsGrid.appendChild(div);
            });
        }
    }

    async function loadExtractors(query, refresh = false) {
        try {
            const params = new URLSearchParams({ q: query || '', refresh: refresh ? 'true' : 'false', limit: '150' });
            const res = await adminFetch(`/api/admin/extractors?${params.toString()}`);
            if (res.status === 401) {
                setAdminToken('');
                setAdminView('login');
                return;
            }
            if (!res.ok) return;
            const data = await res.json();
            if (adminExtractorsMatchCount) {
                adminExtractorsMatchCount.textContent = `${data.totalMatches || 0} de ${data.totalExtractors || 0}`;
            }
            if (adminExtractorsList) {
                adminExtractorsList.innerHTML = '';
                const items = Array.isArray(data.items) ? data.items : [];
                if (items.length === 0) {
                    adminExtractorsList.innerHTML = '<small class="umd-stat-sub">No se encontraron extractores para esa búsqueda.</small>';
                    return;
                }
                items.forEach(name => {
                    const span = document.createElement('span');
                    span.className = 'umd-extractor-chip';
                    span.textContent = name;
                    adminExtractorsList.appendChild(span);
                });
            }
        } catch (ignored) {}
    }

    // Initial lightweight status check for header status dot (public, non-sensitive)
    loadPublicHealthBadge();

    function escapeHtml(str) {
        return String(str ?? '')
            .replace(/&/g, '&amp;')
            .replace(/</g, '&lt;')
            .replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;')
            .replace(/'/g, '&#39;');
    }

    // Toast Notifications
    function showToast(message, type = 'info') {
        const container = document.getElementById('toast-container');
        const toast = document.createElement('div');
        toast.className = `toast toast-${type}`;

        let iconSvg = '';
        if (type === 'success') {
            iconSvg = '<svg viewBox="0 0 24 24" fill="none" stroke="#10b981" stroke-width="2.5" style="width:18px;height:18px;flex-shrink:0"><polyline points="20 6 9 17 4 12"></polyline></svg>';
        } else if (type === 'error') {
            iconSvg = '<svg viewBox="0 0 24 24" fill="none" stroke="#ef4444" stroke-width="2.5" style="width:18px;height:18px;flex-shrink:0"><circle cx="12" cy="12" r="10"></circle><line x1="12" y1="8" x2="12" y2="12"></line><line x1="12" y1="16" x2="12.01" y2="16"></line></svg>';
        } else {
            iconSvg = '<svg viewBox="0 0 24 24" fill="none" stroke="#38bdf8" stroke-width="2.5" style="width:18px;height:18px;flex-shrink:0"><circle cx="12" cy="12" r="10"></circle><line x1="12" y1="16" x2="12.01" y2="16"></line></svg>';
        }

        toast.innerHTML = `${iconSvg}<span>${escapeHtml(message)}</span>`;
        container.appendChild(toast);

        setTimeout(() => {
            toast.style.opacity = '0';
            toast.style.transform = 'translateY(10px)';
            setTimeout(() => toast.remove(), 300);
        }, 4000);
    }
});
