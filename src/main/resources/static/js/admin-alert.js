/* ── 전역: Alert 닫기 버튼 — 처리 결과를 놓치지 않도록 자동으로 닫지 않는다 ── */
(function() {
    function dismissAlert(el) {
        el.style.opacity = '0';
        el.style.maxHeight = el.offsetHeight + 'px';
        setTimeout(function() { el.style.maxHeight = '0'; el.style.padding = '0'; el.style.marginBottom = '0'; }, 300);
        setTimeout(function() { if (el.parentNode) el.parentNode.removeChild(el); }, 600);
    }
    document.addEventListener('DOMContentLoaded', function() {
        document.querySelectorAll('.alert-success, .alert-danger').forEach(function(el) {
            var btn = document.createElement('button');
            btn.type = 'button';
            btn.className = 'alert-close';
            btn.setAttribute('aria-label', '알림 닫기');
            btn.innerHTML = '&times;';
            btn.addEventListener('click', function() { dismissAlert(el); });
            el.appendChild(btn);
        });
    });
})();
