/*
 * 일괄 입력 결과(alerts 프래그먼트의 #bulk-result, #bulk-refill):
 * - (입력 폼이 있으면) 결과 카드(입력 전체가 거부됐으면 오류 알림)를 그 입력 폼 바로 위로 옮겨, 폼 위치로 돌아온 화면에서 바로 보이게 한다
 * - 입력 폼을 다시 채운다(미리보기·거부는 제출한 그대로, 저장 뒤에는 실패한 줄만)
 * - 실패한 줄만 보기, 실패한 줄 복사
 */
(function () {
    var refill = document.getElementById('bulk-refill');
    var form = refill ? document.getElementById(refill.dataset.form) : null;
    var card = document.getElementById('bulk-result')
        || (refill && refill.dataset.mode === 'REJECTED' ? document.querySelector('.alert[data-status="error"]') : null);

    if (form) {
        var details = form.closest('details');
        if (details) details.open = true;
        refillForm(form, readFields(refill));
        if (card) {
            form.parentNode.insertBefore(card, form);
            card.scrollIntoView({ block: 'start' });
        }
    }
    if (card) setUpFailedTools(card);

    function readFields(list) {
        return Array.prototype.map.call(list.querySelectorAll('li'), function (li) {
            return { name: li.dataset.name, value: li.textContent };
        });
    }

    // 다시 채울 값이 없으면(저장했고 실패한 줄이 없음) 폼을 건드리지 않는다
    function refillForm(target, fields) {
        if (fields.length === 0) return;
        target.querySelectorAll('input, textarea, select').forEach(function (el) {
            if (!el.name || el.type === 'hidden' || el.type === 'submit' || el.type === 'button') return;
            var values = fields.filter(function (f) { return f.name === el.name; })
                .map(function (f) { return f.value; });
            if (el.type === 'checkbox' || el.type === 'radio') {
                el.checked = values.indexOf(el.value) >= 0;
            } else if (values.length > 0) {
                el.value = values[0];
            }
        });
    }

    function setUpFailedTools(resultCard) {
        var toggle = document.getElementById('bulk-failed-only');
        var copy = document.getElementById('bulk-copy-failed');
        var status = document.getElementById('bulk-copy-status');
        if (toggle) {
            toggle.addEventListener('click', function () {
                var on = toggle.getAttribute('aria-pressed') !== 'true';
                toggle.setAttribute('aria-pressed', String(on));
                toggle.textContent = on ? '모든 줄 보기' : '실패한 줄만 보기';
                resultCard.classList.toggle('bulk-failed-only', on);
            });
        }
        if (copy) {
            copy.addEventListener('click', function () {
                var lines = Array.prototype.map.call(
                    resultCard.querySelectorAll('tr[data-status="FAILED"] .bulk-input'),
                    function (cell) { return cell.textContent; });
                copyText(lines.join('\n'), function (ok) {
                    status.textContent = ok ? '실패한 ' + lines.length + '줄을 복사했습니다.'
                        : '복사하지 못했습니다. 표에서 직접 선택해 복사하세요.';
                });
            });
        }
    }

    // HTTPS가 아니면 navigator.clipboard가 없어 선택 후 복사로 대신한다
    function copyText(text, done) {
        if (navigator.clipboard && window.isSecureContext) {
            navigator.clipboard.writeText(text).then(function () { done(true); }, function () { done(fallbackCopy(text)); });
            return;
        }
        done(fallbackCopy(text));
    }

    function fallbackCopy(text) {
        var area = document.createElement('textarea');
        area.value = text;
        area.setAttribute('readonly', '');
        area.setAttribute('aria-hidden', 'true');
        area.style.position = 'fixed';
        area.style.opacity = '0';
        document.body.appendChild(area);
        area.select();
        var ok = false;
        try { ok = document.execCommand('copy'); } catch (e) { ok = false; }
        document.body.removeChild(area);
        return ok;
    }
})();
