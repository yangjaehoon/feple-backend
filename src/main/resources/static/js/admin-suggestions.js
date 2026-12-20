(function () {
    function byId(id) { return document.getElementById(id); }

    function bindModal(modalId, openSelector, closeButtonId, onOpen) {
        var modal = byId(modalId);
        document.querySelectorAll(openSelector).forEach(function (btn) {
            btn.addEventListener('click', function () {
                onOpen(btn);
                modal.style.display = 'flex';
            });
        });
        byId(closeButtonId).addEventListener('click', function () { modal.style.display = 'none'; });
    }

    function initApprove(options) {
        var form = byId('approve-form');
        var error = byId('approve-error');
        var combobox = new window.AdminSearchCombobox({
            elId: 'approve-combobox',
            label: options.targetLabel,
            placeholder: options.placeholder,
            searchText: options.searchText,
            renderLabel: options.renderLabel
        });
        combobox.populate(options.targets);
        combobox.addEventListener('change', function () { error.style.display = 'none'; });

        bindModal('approve-modal', '.open-approve-btn', 'approve-close-btn', function (btn) {
            form.action = options.baseUrl + '/' + btn.dataset.id + '/approve';
            byId('approve-name').textContent = btn.dataset.name;
            byId('approve-target-id').value = '';
            error.style.display = 'none';
            combobox.reset();
        });

        form.addEventListener('submit', function (e) {
            if (!combobox.value) {
                e.preventDefault();
                combobox.setError(true);
                error.style.display = 'block';
                return;
            }
            byId('approve-target-id').value = combobox.value;
        });
    }

    function initDismiss(options) {
        var form = byId('dismiss-form');
        var note = byId('dismiss-note');

        bindModal('dismiss-modal', '.open-dismiss-btn', 'dismiss-close-btn', function (btn) {
            form.action = options.baseUrl + '/' + btn.dataset.id + '/dismiss';
            byId('dismiss-name').textContent = btn.dataset.name;
            note.value = '';
        });

        form.addEventListener('submit', function () {
            byId('dismiss-process-note').value = note.value.trim();
        });

        document.querySelectorAll('.reason-chip').forEach(function (chip) {
            chip.addEventListener('click', function () { note.value = chip.dataset.reason; });
        });
    }

    /**
     * 페스티벌/아티스트 신청 목록의 "기존 항목과 연결"·"거절" 모달 공통 동작.
     * options: { baseUrl, targets, targetLabel, placeholder, searchText, renderLabel }
     */
    window.AdminSuggestions = {
        init: function (options) {
            initApprove(options);
            initDismiss(options);
        }
    };
})();
