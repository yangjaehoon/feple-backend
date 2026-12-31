/*
 * 입력 중인 폼을 이 브라우저에 임시 저장한다(form[data-draft-key]).
 * 다른 페이지로 나갔다 돌아오면 "불러오기"로 이어서 쓸 수 있다. 저장(submit)할 때 바로 지우지 않고
 * "제출함" 표시만 남긴 뒤, 다음에 폼을 열 때 지운다 — 저장이 끝났거나(성공 페이지로 이동), 서버가 오류로
 * 폼을 다시 그려 입력값을 채워 줬기 때문이다. 세션이 만료돼 로그인 화면(unsaved=true)으로 튕긴 경우에는
 * admin-draft-unsaved.js가 이 표시를 거둬, 다시 로그인해 폼을 열면 불러오기를 권한다.
 * 파일(포스터)은 브라우저가 저장을 허락하지 않아 다시 골라야 한다. 숨은 칸은 서버가 넣은 값이라 저장하지 않는다.
 * 다른 submit 핸들러가 제출을 막았는지 보려고 폼 스크립트들보다 뒤에 불러온다.
 */
(function () {
    var form = document.querySelector('form[data-draft-key]');
    if (!form || !storageAvailable()) return;

    var STORAGE_PREFIX = 'feple-admin-draft:';
    var SAVE_DELAY_MS = 400;
    var MAX_AGE_MS = 14 * 24 * 60 * 60 * 1000; // 오래된 임시 저장은 버린다
    var SKIPPED_TYPES = ['file', 'hidden', 'submit', 'button', 'reset', 'password'];
    var key = STORAGE_PREFIX + form.dataset.draftKey;
    var saveTimer = null;
    // 불러오기·버리기를 고르기 전에는 새 입력으로 이전 임시 저장을 덮어쓰지 않는다
    var pendingChoice = false;

    function storageAvailable() {
        try {
            var probe = '__feple_draft_probe__';
            window.localStorage.setItem(probe, probe);
            window.localStorage.removeItem(probe);
            return true;
        } catch (e) {
            return false;
        }
    }

    function draftFields() {
        return Array.prototype.filter.call(form.querySelectorAll('input[name], textarea[name], select[name]'), function (field) {
            return SKIPPED_TYPES.indexOf(field.type) < 0 && !field.dataset.draftSkip;
        });
    }

    function isChoice(field) {
        return field.type === 'checkbox' || field.type === 'radio';
    }

    // 체크박스·라디오는 고른 값 목록, 나머지는 값 하나
    function snapshot() {
        var values = {};
        draftFields().forEach(function (field) {
            if (isChoice(field)) {
                values[field.name] = values[field.name] || [];
                if (field.checked) values[field.name].push(field.value);
            } else if (field.multiple) {
                values[field.name] = Array.prototype.filter.call(field.options, function (o) { return o.selected; })
                    .map(function (o) { return o.value; });
            } else {
                values[field.name] = field.value;
            }
        });
        return values;
    }

    function hasInput(values) {
        return Object.keys(values).some(function (name) {
            var value = values[name];
            return Array.isArray(value) ? value.length > 0 : value.trim() !== '';
        });
    }

    function save() {
        var values = snapshot();
        try {
            if (hasInput(values)) {
                window.localStorage.setItem(key, JSON.stringify({ savedAt: Date.now(), values: values }));
            } else {
                window.localStorage.removeItem(key);
            }
        } catch (e) {
            // 저장 공간이 꽉 찼으면 임시 저장만 포기한다(입력에는 영향 없음)
        }
    }

    function scheduleSave() {
        if (pendingChoice) return;
        clearTimeout(saveTimer);
        saveTimer = setTimeout(save, SAVE_DELAY_MS);
    }

    function load() {
        try {
            var draft = JSON.parse(window.localStorage.getItem(key));
            // 제출한 뒤 남은 임시 저장은 이미 저장됐거나 서버가 폼에 다시 채워 줬으므로 권하지 않는다
            if (!draft || !draft.values || draft.submittedAt || Date.now() - draft.savedAt > MAX_AGE_MS) {
                window.localStorage.removeItem(key);
                return null;
            }
            return draft;
        } catch (e) {
            window.localStorage.removeItem(key);
            return null;
        }
    }

    function discard() {
        clearTimeout(saveTimer);
        window.localStorage.removeItem(key);
    }

    // 제출 직전의 값을 "제출함" 표시와 함께 남긴다 — 저장이 실패해 로그인 화면으로 튕기면 되살릴 수 있게
    function markSubmitted() {
        clearTimeout(saveTimer);
        var values = snapshot();
        try {
            if (hasInput(values)) {
                var now = Date.now();
                window.localStorage.setItem(key, JSON.stringify({ savedAt: now, submittedAt: now, values: values }));
            } else {
                window.localStorage.removeItem(key);
            }
        } catch (e) {
            // 저장 공간이 꽉 찼으면 임시 저장만 포기한다
        }
    }

    // 값을 넣은 뒤 input·change를 보내 종료일 보정·지도 마커·기간 안내 같은 연결된 화면도 따라오게 한다
    function restore(values) {
        draftFields().forEach(function (field) {
            if (!(field.name in values)) return;
            var value = values[field.name];
            if (isChoice(field)) {
                field.checked = Array.isArray(value) && value.indexOf(field.value) >= 0;
            } else if (field.multiple) {
                Array.prototype.forEach.call(field.options, function (o) { o.selected = value.indexOf(o.value) >= 0; });
            } else {
                field.value = value;
            }
            field.dispatchEvent(new Event('input', { bubbles: true }));
            field.dispatchEvent(new Event('change', { bubbles: true }));
        });
    }

    function formatTime(ms) {
        var d = new Date(ms);
        var pad = function (n) { return (n < 10 ? '0' : '') + n; };
        return (d.getMonth() + 1) + '월 ' + d.getDate() + '일 ' + pad(d.getHours()) + ':' + pad(d.getMinutes());
    }

    function button(label, className, onClick) {
        var b = document.createElement('button');
        b.type = 'button';
        b.className = 'btn btn-sm ' + className;
        b.textContent = label;
        b.addEventListener('click', onClick);
        return b;
    }

    function showRestoreBanner(draft) {
        var banner = document.createElement('div');
        banner.id = 'draft-banner';
        banner.className = 'alert alert-warning draft-banner';
        banner.setAttribute('role', 'status');
        var text = document.createElement('span');
        text.textContent = formatTime(draft.savedAt) + '에 임시 저장한 입력이 있습니다. 포스터 이미지는 저장되지 않아 다시 골라야 합니다.'
            + ' 불러오거나 버리기 전에는 새로 입력한 내용을 임시 저장하지 않습니다.';
        banner.appendChild(text);
        banner.appendChild(button('불러오기', 'btn-primary', function () {
            pendingChoice = false;
            restore(draft.values);
            banner.remove();
            save();
        }));
        banner.appendChild(button('버리기', 'btn-secondary', function () {
            pendingChoice = false;
            discard();
            banner.remove();
            save();
        }));
        form.parentNode.insertBefore(banner, form);
    }

    var draft = load();
    // 서버가 오류로 폼을 다시 그린 경우에는 방금 보낸 값이 이미 들어 있고, 제출한 임시 저장은 load()가 지운다
    if (draft) {
        pendingChoice = true;
        showRestoreBanner(draft);
    } else if (form.dataset.draftSaveOnLoad === 'true') {
        // 서버가 오류·저장 전 확인으로 폼을 다시 그렸으면 아무것도 고치지 않고 나가도 잃지 않게 바로 저장한다
        // (빈 새 폼은 기본 선택값만 있어 저장하지 않는다 — 다음에 열 때 빈 임시 저장을 권하지 않도록)
        save();
    }

    form.addEventListener('input', scheduleSave);
    form.addEventListener('change', scheduleSave);
    form.addEventListener('submit', function (e) {
        // 다른 핸들러가 제출을 막았으면(필수 칸 누락 등) 임시 저장을 그대로 둔다
        if (!e.defaultPrevented) markSubmitted();
    });
})();
