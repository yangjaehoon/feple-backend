(function () {
    var pendingAction = null;
    var previousFocus = null;

    function setButtonLoading(btn) {
        // form.submit()은 submit 이벤트를 발생시키지 않아 진행 바가 자동으로 안 뜬다 — 여기서 직접 시작
        if (window.AdminProgress) window.AdminProgress.start();
        if (!btn) return;
        btn.disabled = true;
        btn.setAttribute('aria-busy', 'true');
        btn.classList.add('btn-submitting');
        btn.dataset.origText = btn.textContent;
        btn.textContent = '처리 중...';
    }

    function showModal(message, action) {
        var modal = document.getElementById('adminConfirmModal');
        if (!modal) {
            if (window.confirm(message)) action();
            return;
        }
        previousFocus = document.activeElement;
        document.getElementById('adminConfirmMsg').textContent = message;
        pendingAction = action;
        modal.style.display = 'flex';
        var cancelBtn = document.getElementById('adminConfirmCancel');
        if (cancelBtn) cancelBtn.focus();
    }

    function hideModal() {
        var modal = document.getElementById('adminConfirmModal');
        if (modal) modal.style.display = 'none';
        pendingAction = null;
        if (previousFocus) { previousFocus.focus(); previousFocus = null; }
    }

    document.addEventListener('DOMContentLoaded', function () {
        var cancelBtn = document.getElementById('adminConfirmCancel');
        var okBtn = document.getElementById('adminConfirmOk');
        var modal = document.getElementById('adminConfirmModal');

        if (!modal) return;

        if (cancelBtn) cancelBtn.addEventListener('click', hideModal);
        if (okBtn) okBtn.addEventListener('click', function () {
            var action = pendingAction;
            hideModal();
            if (action) action();
        });
        modal.addEventListener('click', function (e) {
            if (e.target === modal) hideModal();
        });
    });

    // 키보드: Escape 닫기 + Tab 포커스 트랩
    document.addEventListener('keydown', function (e) {
        var modal = document.getElementById('adminConfirmModal');
        if (!modal || modal.style.display === 'none') return;
        if (e.key === 'Escape') { hideModal(); return; }
        if (e.key === 'Tab') {
            var cancelBtn = document.getElementById('adminConfirmCancel');
            var okBtn = document.getElementById('adminConfirmOk');
            if (!cancelBtn || !okBtn) return;
            if (e.shiftKey) {
                if (document.activeElement === cancelBtn) { e.preventDefault(); okBtn.focus(); }
            } else {
                if (document.activeElement === okBtn) { e.preventDefault(); cancelBtn.focus(); }
            }
        }
    });

    // 버튼[data-confirm] 클릭 가로채기
    document.addEventListener('click', function (e) {
        var btn = e.target.closest('button[data-confirm]');
        if (!btn) return;
        e.preventDefault();
        var msg = btn.dataset.confirm;
        var form = btn.form || btn.closest('form');
        showModal(msg, function () {
            setButtonLoading(btn);
            if (form) form.submit();
        });
    });

    // 폼[data-confirm] submit 가로채기
    document.addEventListener('submit', function (e) {
        var form = e.target;
        if (!form.hasAttribute('data-confirm')) return;
        e.preventDefault();
        var msg = form.dataset.confirm;
        confirmAndSubmit(msg, form, form.querySelector('button[type=submit], input[type=submit]'));
    });

    // data-confirm 없는 폼 제출 시 로딩 상태
    // bubble phase + setTimeout: 페이지별 검증 핸들러가 e.preventDefault()를 호출했으면 버튼 상태를 변경하지 않음
    // 누른 버튼(e.submitter)에 "처리 중"을 표시하고, 같은 폼의 다른 제출 버튼(일괄 입력의 미리보기·저장 등)도 잠가 두 번 제출되지 않게 한다
    document.addEventListener('submit', function (e) {
        var form = e.target;
        if (form.hasAttribute('data-confirm')) return;
        var capturedEvent = e;
        var pressed = e.submitter || form.querySelector('button[type=submit], input[type=submit]');
        setTimeout(function () {
            if (capturedEvent.defaultPrevented) return;
            setButtonLoading(pressed);
            Array.prototype.forEach.call(form.elements, function (el) {
                if (el !== pressed && (el.type === 'submit') && !el.disabled) el.disabled = true;
            });
        }, 0);
    });

    // select[data-autosubmit] 자동 제출
    document.addEventListener('change', function (e) {
        var sel = e.target;
        if (sel.tagName !== 'SELECT' || !sel.hasAttribute('data-autosubmit')) return;
        var form = sel.closest('form');
        if (form) form.submit();
    });

    /** 확인을 받은 뒤 폼을 제출한다. 응답이 늦어도 두 번 제출되지 않도록 버튼을 잠근다. */
    function confirmAndSubmit(message, form, submitBtn) {
        showModal(message, function () {
            setButtonLoading(submitBtn);
            form.submit();
        });
    }

    window.AdminConfirm = { show: showModal, submit: confirmAndSubmit };
})();
