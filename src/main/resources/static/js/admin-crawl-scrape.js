(function () {
    // ════════════════════════════════════════════════════════
    //  웹 스크래핑 탭
    // ════════════════════════════════════════════════════════

    /* ── 소스 카드 선택 ── */
    document.querySelectorAll('.source-card').forEach(function (card) {
        card.addEventListener('click', function () {
            document.querySelectorAll('.source-card').forEach(function (c) { c.classList.remove('selected'); });
            card.classList.add('selected');
        });
    });
    document.getElementById('crawlUrl').addEventListener('input', function () {
        document.getElementById('btnStartCrawl').disabled = this.value.trim().length === 0;
    });

    /* ── 스크래핑 시작 ── */
    document.getElementById('btnStartCrawl').addEventListener('click', function () {
        var url    = document.getElementById('crawlUrl').value.trim();
        var source = document.querySelector('input[name="crawlSource"]:checked').value;
        if (!url) return;

        document.getElementById('scrapeEmptyState').style.display   = 'none';
        document.getElementById('scrapeResultForm').classList.add('d-none');
        document.getElementById('scrapeLoading').classList.remove('d-none');
        document.getElementById('scrapeApplyResult').style.display  = 'none';

        var btn = document.getElementById('btnStartCrawl');
        btn.disabled = true;
        btn.innerHTML = '<span class="spinner"></span>분석 중...';

        var headers = Object.assign({ 'Content-Type': 'application/json' }, window.AdminUtils.getCsrfHeaders());

        window.AdminUtils.requestJson(CrawlUrls.scrape, {
            method: 'POST', headers: headers,
            body: JSON.stringify({ url: url, source: source })
        }, '스크래핑 실패')
        .then(function (data) {
            document.getElementById('scrapeLoading').classList.add('d-none');
            btn.disabled = (document.getElementById('crawlUrl').value.trim().length === 0);
            btn.innerHTML = '스크래핑 시작';
            renderScrapeResult(data);
        })
        .catch(function (err) {
            document.getElementById('scrapeLoading').classList.add('d-none');
            document.getElementById('scrapeEmptyState').style.display = 'block';
            btn.disabled = false;
            btn.innerHTML = '스크래핑 시작';
            window.AdminCrawl.showApplyResult('error', '스크래핑 실패: ' + window.AdminUtils.escapeHtml(err.message));
        });
    });

    function renderScrapeResult(data) {
        var sourceDisplayNames = { interpark: '인터파크', yes24: '예스24', melon: '멜론티켓', direct: '직접 입력' };
        document.getElementById('scrapeSourceLabel').textContent = sourceDisplayNames[data.source] || data.source;

        var warnEl = document.getElementById('scrapeWarnMsg');
        if (data.warning) { warnEl.textContent = data.warning; warnEl.classList.remove('d-none'); }
        else { warnEl.classList.add('d-none'); }

        document.getElementById('scrapeTitle').value      = data.title       || '';
        document.getElementById('scrapeTitleEn').value    = '';
        document.getElementById('scrapeDesc').value       = data.description || '';
        document.getElementById('scrapeLocation').value   = data.location    || '';
        document.getElementById('scrapeStartDate').value  = data.startDate   || '';
        document.getElementById('scrapeEndDate').value    = data.endDate     || '';
        document.getElementById('scrapeRegion').value     = '';
        document.querySelectorAll('input[name="scrapeGenres"]').forEach(function (cb) { cb.checked = false; });

        var img      = document.getElementById('scrapePosterImg');
        var emptyDiv = document.getElementById('scrapePosterEmpty');
        if (data.posterImageUrl) {
            img.src           = data.posterImageUrl;
            img.classList.remove('d-none');
            emptyDiv.style.display = 'none';
        } else {
            img.classList.add('d-none');
            emptyDiv.style.display = 'flex';
        }

        document.getElementById('scrapeResultForm').classList.remove('d-none');
        document.getElementById('scrapeApplyResult').style.display = 'none';
        setRegisterButton(false, REGISTER_LABEL);
    }

    /* ── 페스티벌 등록 ── */
    var REGISTER_LABEL = '페스티벌 등록하기';

    function setRegisterButton(disabled, html) {
        var btn = document.getElementById('btnRegisterFestival');
        btn.disabled = disabled;
        btn.innerHTML = html;
    }

    function showRegisterResult(className, html) {
        var el = document.getElementById('scrapeApplyResult');
        el.className = 'apply-result ' + className;
        el.innerHTML = html;
        el.style.display = 'block';
    }

    // 일반 등록 화면과 같은 저장 전 확인(같은 제목·겹치는 기간, 긴 기간) — 보고 나서 그래도 등록할 수 있다
    function showWarnings(warnings) {
        var items = warnings.map(function (w) { return '<li>' + window.AdminUtils.escapeHtml(w) + '</li>'; }).join('');
        showRegisterResult('partial',
            '<strong>등록 전에 확인해주세요.</strong><ul style="margin:8px 0 12px 18px;">' + items + '</ul>'
            + '<button type="button" class="btn btn-primary btn-sm" id="btnConfirmRegister">확인했고 등록합니다</button>');
        document.getElementById('btnConfirmRegister').addEventListener('click', function () {
            this.disabled = true;
            submitFestival(true);
        });
    }

    function buildRegisterBody(confirmWarnings) {
        var genres = [];
        document.querySelectorAll('input[name="scrapeGenres"]:checked').forEach(function (cb) { genres.push(cb.value); });
        return {
            title:           document.getElementById('scrapeTitle').value.trim(),
            titleEn:         document.getElementById('scrapeTitleEn').value.trim() || null,
            description:     document.getElementById('scrapeDesc').value.trim(),
            location:        document.getElementById('scrapeLocation').value.trim(),
            startDate:       document.getElementById('scrapeStartDate').value,
            endDate:         document.getElementById('scrapeEndDate').value,
            region:          document.getElementById('scrapeRegion').value || null,
            genres:          genres,
            confirmWarnings: confirmWarnings
        };
    }

    function submitFestival(confirmWarnings) {
        setRegisterButton(true, '<span class="spinner"></span>등록 중...');
        var headers = Object.assign({ 'Content-Type': 'application/json' }, window.AdminUtils.getCsrfHeaders());

        window.AdminUtils.requestJson(CrawlUrls.scrapeApply, {
            method: 'POST', headers: headers,
            body: JSON.stringify(buildRegisterBody(confirmWarnings))
        }, '등록 실패')
        .then(function (result) {
            if (result.warnings) {
                setRegisterButton(false, REGISTER_LABEL);
                showWarnings(result.warnings);
                return;
            }
            // 다시 누르면 같은 페스티벌이 하나 더 생긴다 — 새로 스크래핑하거나 초기화할 때까지 막아 둔다
            setRegisterButton(true, '등록 완료');
            showRegisterResult('success', '페스티벌이 등록되었습니다. <a href="' + CrawlUrls.festivalDetailBase + '/' + result.festivalId
                + '" style="color:var(--primary); text-decoration:underline; font-weight:700;">상세 보기 →</a>');
        })
        .catch(function (err) {
            setRegisterButton(false, REGISTER_LABEL);
            showRegisterResult('error', '오류: ' + window.AdminUtils.escapeHtml(err.message));
        });
    }

    document.getElementById('btnRegisterFestival').addEventListener('click', function () {
        var title     = document.getElementById('scrapeTitle').value.trim();
        var startDate = document.getElementById('scrapeStartDate').value;
        var endDate   = document.getElementById('scrapeEndDate').value;

        if (!title)               { window.AdminCrawl.showApplyResult('error', '제목을 입력해주세요.'); document.getElementById('scrapeTitle').focus(); return; }
        if (!startDate || !endDate) { window.AdminCrawl.showApplyResult('error', '시작일과 종료일을 입력해주세요.'); return; }
        submitFestival(false);
    });

    /* ── 초기화 ── */
    document.getElementById('btnScrapeReset').addEventListener('click', function () {
        document.getElementById('scrapeResultForm').classList.add('d-none');
        document.getElementById('scrapeEmptyState').style.display  = 'block';
        setRegisterButton(false, REGISTER_LABEL);
    });
})();
