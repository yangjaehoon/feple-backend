(function () {
    // ════════════════════════════════════════════════════════
    //  크롤링 대시보드 공용 인프라 — 페스티벌 콤보박스, 토스트, quota, 파일 미리보기
    //  admin-crawl-scrape.js / admin-crawl-timetable-ocr.js / admin-crawl-lineup-ocr.js 보다 먼저, admin-search-combobox.js 보다 나중에 로드되어야 함
    // ════════════════════════════════════════════════════════

    var festivalMap = {}; // id → {title, startDate, endDate}

    // 타임테이블/라인업 OCR 탭이 공통으로 쓰는 날짜 범위 조회 + <input type="date"> min/max 속성 빌더
    function getFestivalDateRange(fid) {
        var f = festivalMap[fid];
        return { startDate: (f && f.startDate) || '', endDate: (f && f.endDate) || '' };
    }

    function dateBoundsAttrs(minDate, maxDate) {
        var attrs = '';
        if (minDate) attrs += ' min="' + minDate + '"';
        if (maxDate) attrs += ' max="' + maxDate + '"';
        return attrs;
    }

    function createFestivalCombobox(elId) {
        return new window.AdminSearchCombobox({
            elId: elId,
            label: '페스티벌',
            placeholder: '페스티벌 검색...',
            searchText: function (festival) { return festival.title.toLowerCase(); },
            renderLabel: function (festival) { return festival.title; }
        });
    }

    var ocrSelect    = createFestivalCombobox('selFestival');
    var lineupSelect = createFestivalCombobox('selLineupFestival');

    window.AdminUtils.initTabs();

    /* ── Gemini 사용량 ── */
    function loadQuota() {
        fetch(CrawlUrls.quota)
            .then(function (r) { return r.json(); })
            .then(function (q) { renderQuota(q); })
            .catch(function () {});
    }

    function renderQuota(q) {
        var pct = q.limit > 0 ? Math.min(100, Math.round(q.used / q.limit * 100)) : 0;
        var text = q.used + ' / ' + q.limit + '회 사용 (' + q.remaining + '회 남음)';
        var color = pct >= 90 ? 'var(--danger)' : (pct >= 70 ? 'var(--warning-text)' : 'var(--success)');

        ['quotaFill', 'quotaFillLineup'].forEach(function (id) {
            var el = document.getElementById(id);
            if (el) { el.style.width = pct + '%'; el.style.background = color; }
        });
        ['quotaText', 'quotaTextLineup'].forEach(function (id) {
            var el = document.getElementById(id);
            if (el) { el.textContent = text; el.style.color = color; }
        });
    }

    loadQuota();

    /* ── 페스티벌 목록 로드 ── */
    fetch(CrawlUrls.festivals)
        .then(function (r) { return r.json(); })
        .then(function (festivals) {
            festivals.forEach(function (f) { festivalMap[f.id] = f; });
            ocrSelect.populate(festivals);
            lineupSelect.populate(festivals);
        })
        .catch(function () {});

    /* ── 공용 토스트 (스크래핑/타임테이블 OCR/라인업 OCR 결과 안내, HTML 콘텐츠 허용) ── */
    var TOAST_AUTO_HIDE_MS = 5000;
    var _toastTimer = null;

    function showApplyResult(type, msg) {
        var toast = document.getElementById('applyToast');
        document.getElementById('applyToastBody').innerHTML = msg;
        toast.className = type + ' visible';
        clearTimeout(_toastTimer);
        // 오류는 OCR처럼 오래 기다린 뒤 뜨는 경우가 많아 자동으로 닫으면 놓치기 쉽다 — 닫기 버튼으로만 닫는다
        if (type !== 'error') _toastTimer = setTimeout(hideToast, TOAST_AUTO_HIDE_MS);
    }

    function hideToast() {
        document.getElementById('applyToast').classList.remove('visible');
    }

    document.getElementById('applyToastClose').addEventListener('click', hideToast);

    /* ── OCR 업로드 파일 미리보기 (타임테이블/라인업 공용) ── */
    function showUploadedPreview(zoneId, fileInputId, file) {
        var zone = document.getElementById(zoneId);
        var reader = new FileReader();
        reader.onload = function (e) {
            zone.innerHTML =
                '<div class="upload-preview-state">' +
                '<img class="upload-preview-thumb" src="' + e.target.result + '" alt="미리보기">' +
                '<div class="upload-preview-info">' +
                '<div class="upload-preview-name">' + window.AdminUtils.escapeHtml(file.name) + '</div>' +
                '<div class="upload-preview-size">' + (file.size / 1024).toFixed(0) + ' KB</div>' +
                '</div>' +
                '<button type="button" class="btn btn-secondary btn-sm upload-preview-reselect">다시 선택</button>' +
                '</div>';
            zone.querySelector('.upload-preview-reselect').addEventListener('click', function (evt) {
                evt.stopPropagation();
                document.getElementById(fileInputId).click();
            });
        };
        reader.readAsDataURL(file);
    }

    window.AdminCrawl = {
        ocrSelect:          ocrSelect,
        lineupSelect:       lineupSelect,
        festivalMap:        festivalMap,
        getFestivalDateRange: getFestivalDateRange,
        dateBoundsAttrs:    dateBoundsAttrs,
        loadQuota:          loadQuota,
        showApplyResult:    showApplyResult,
        hideToast:          hideToast,
        showUploadedPreview: showUploadedPreview
    };
})();
