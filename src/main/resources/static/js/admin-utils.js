(function () {
    var TOAST_AUTO_HIDE_MS = 4000;
    var toastTimer = null;

    /** 탭 버튼과 패널의 관계·선택 상태를 화면 낭독기와 AI 브라우저가 읽을 수 있게 표시한다. */
    function describeTab(btn) {
        var panel = document.getElementById('tab-' + btn.dataset.tab);
        btn.id = btn.id || 'tab-btn-' + btn.dataset.tab;
        btn.setAttribute('role', 'tab');
        btn.setAttribute('aria-selected', String(btn.classList.contains('active')));
        btn.parentElement.setAttribute('role', 'tablist');
        if (!panel) return;
        btn.setAttribute('aria-controls', panel.id);
        panel.setAttribute('role', 'tabpanel');
        panel.setAttribute('aria-labelledby', btn.id);
    }

    window.AdminUtils = {
        initTabs: function (hashKeys) {
            var validHashes = hashKeys || [];

            function activate(tabName) {
                document.querySelectorAll('.header-tab-btn').forEach(function (b) {
                    b.classList.remove('active');
                    b.setAttribute('aria-selected', 'false');
                });
                document.querySelectorAll('.tab-panel').forEach(function (p) { p.classList.remove('active'); });
                var btn = document.querySelector('.header-tab-btn[data-tab="' + tabName + '"]');
                if (btn) {
                    btn.classList.add('active');
                    btn.setAttribute('aria-selected', 'true');
                }
                var panel = document.getElementById('tab-' + tabName);
                if (panel) panel.classList.add('active');
                if (validHashes.length > 0) {
                    history.replaceState(null, '', window.location.pathname + window.location.search + '#' + tabName);
                }
            }

            document.querySelectorAll('.header-tab-btn').forEach(function (btn) {
                describeTab(btn);
                btn.addEventListener('click', function () { activate(btn.dataset.tab); });
            });

            if (validHashes.length > 0) {
                var hash = window.location.hash.replace('#', '');
                if (validHashes.indexOf(hash) !== -1) activate(hash);
            }
        },
        getCsrfHeaders: function () {
            var tokenEl  = document.querySelector('meta[name="_csrf"]');
            var headerEl = document.querySelector('meta[name="_csrf_header"]');
            if (!tokenEl || !headerEl) return {};
            var h = {};
            h[headerEl.content] = tokenEl.content;
            return h;
        },
        /**
         * Response 파싱 + 실패 시 서버 error 메시지(or defaultErrorMsg)로 reject.
         * 응답 자체에 대한 후처리(진행률 표시 등)가 fetch 직후 필요한 경우 이 함수를 직접 사용.
         */
        parseJsonOrThrow: function (r, defaultErrorMsg) {
            if (r.ok) return r.json();
            return r.json().catch(function () { return {}; }).then(function (e) {
                throw new Error(e.error || defaultErrorMsg || '요청에 실패했습니다.');
            });
        },
        /**
         * fetch 호출 + JSON 파싱 + 실패 시 서버 error 메시지(or defaultErrorMsg)로 reject.
         * 성공 시 파싱된 JSON을 resolve.
         */
        requestJson: function (url, options, defaultErrorMsg) {
            var self = this;
            return fetch(url, options).then(function (r) { return self.parseJsonOrThrow(r, defaultErrorMsg); });
        },
        escapeHtml: function (str) {
            if (!str) return '';
            return String(str)
                .replace(/&/g, '&amp;')
                .replace(/</g, '&lt;')
                .replace(/>/g, '&gt;')
                .replace(/"/g, '&quot;');
        },
        /**
         * input[type=file] 선택 파일을 Data URL로 읽어 callback(dataUrl)을 호출.
         * maxSizeMb 초과 시 errorElId 요소를 표시하고 input을 초기화한 뒤 callback 미호출.
         */
        readImageAsDataUrl: function (input, callback, maxSizeMb, errorElId) {
            if (!input.files || !input.files[0]) return;
            var file = input.files[0];
            var maxBytes = (maxSizeMb || 5) * 1024 * 1024;
            var errorEl = errorElId ? document.getElementById(errorElId) : null;
            if (file.size > maxBytes) {
                if (errorEl) errorEl.style.display = 'block';
                input.value = '';
                return;
            }
            if (errorEl) errorEl.style.display = 'none';
            var reader = new FileReader();
            reader.onload = function (e) { callback(e.target.result); };
            reader.readAsDataURL(file);
        },
        /**
         * 폼 입력값 변경 시 페이지 이탈 경고 등록.
         * 폼 submit 시 자동 해제되어 서버 제출 시에는 경고가 뜨지 않음.
         */
        initDirtyGuard: function () {
            var dirty = false;
            document.querySelectorAll('form input, form textarea, form select').forEach(function (el) {
                el.addEventListener('input', function () { dirty = true; });
                el.addEventListener('change', function () { dirty = true; });
            });
            document.querySelectorAll('form').forEach(function (form) {
                form.addEventListener('submit', function () { dirty = false; });
            });
            window.addEventListener('beforeunload', function (e) {
                if (!dirty) return;
                e.preventDefault();
                e.returnValue = '';
            });
        },
        /**
         * 전역 토스트 알림 표시. type: 'success' | 'error' | 'partial'
         * 오류는 놓치지 않도록 닫기 버튼으로만 닫는다.
         */
        showToast: function (msg, type) {
            var toast = document.getElementById('applyToast');
            var body = document.getElementById('applyToastBody');
            var closeBtn = document.getElementById('applyToastClose');
            if (!toast || !body) return;
            body.textContent = msg;
            toast.className = (type || 'success') + ' visible';
            function hide() {
                clearTimeout(toastTimer);
                toast.classList.remove('visible');
            }
            clearTimeout(toastTimer);
            if (type !== 'error') toastTimer = setTimeout(hide, TOAST_AUTO_HIDE_MS);
            if (closeBtn) closeBtn.onclick = hide;
        }
    };

    // 'active' 클래스(색상)로만 구분되던 현재 메뉴·필터를 보조 기술과 AI 브라우저도 알 수 있게 표시한다
    document.addEventListener('DOMContentLoaded', function () {
        document.querySelectorAll('a.sb-link.active, a.type-tab.active').forEach(function (link) {
            link.setAttribute('aria-current', 'page');
        });
    });

    // Mobile sidebar toggle
    document.addEventListener('DOMContentLoaded', function () {
        var menuBtn = document.querySelector('.topbar-menu-btn');
        var overlay = document.querySelector('.sb-overlay');
        var sidebar = document.querySelector('.sidebar');

        function openSidebar() {
            sidebar.classList.add('sb-open');
            overlay.classList.add('visible');
            document.body.style.overflow = 'hidden';
        }
        function closeSidebar() {
            sidebar.classList.remove('sb-open');
            overlay.classList.remove('visible');
            document.body.style.overflow = '';
        }

        if (menuBtn) menuBtn.addEventListener('click', openSidebar);
        if (overlay) overlay.addEventListener('click', closeSidebar);
    });

    // 단축키: '/' → 사이드바 전역 검색 포커스, Esc → 포커스 해제
    // (모바일은 사이드바가 접혀 있어 제외)
    document.addEventListener('keydown', function (e) {
        if (e.key !== '/' || e.ctrlKey || e.metaKey || e.altKey) return;
        if (window.matchMedia && window.matchMedia('(max-width: 900px)').matches) return;
        var t = e.target;
        if (t && (t.tagName === 'INPUT' || t.tagName === 'TEXTAREA' || t.isContentEditable)) return;
        var search = document.querySelector('.sb-search-input');
        if (!search) return;
        e.preventDefault();
        search.focus();
        search.select();
    });
    document.addEventListener('DOMContentLoaded', function () {
        var sbSearch = document.querySelector('.sb-search-input');
        if (sbSearch) {
            sbSearch.addEventListener('keydown', function (e) {
                if (e.key === 'Escape') sbSearch.blur();
            });
        }
    });
})();
