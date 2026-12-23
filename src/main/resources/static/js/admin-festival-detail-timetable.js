(function () {
    // 백엔드 PerformanceTime.isOvernight()과 동일한 판단 기준 — "HH:MM" 문자열은
    // 24시간제 2자리 zero-pad 포맷이라 사전순 비교가 곧 시간 순서 비교와 같다.
    function isOvernight(start, end) {
        return start >= '12:00' && end <= '06:00';
    }

    function validateTimetable(form) {
        var hiddenName = document.getElementById('artistNameHidden');
        if (hiddenName && !hiddenName.value.trim()) {
            var sel = document.getElementById('artistSelect');
            if (sel) { sel.style.borderColor = 'var(--danger)'; sel.focus(); }
            return false;
        }
        var festivalDate = document.getElementById('autoFestivalDate').value;
        if (!festivalDate) {
            var crewNameVal = (document.getElementById('crewNameInput') || {}).value || '';
            if (crewNameVal.trim()) {
                var crewDateEl = document.getElementById('crewDateInput');
                if (crewDateEl) { crewDateEl.style.borderColor = 'var(--danger)'; crewDateEl.focus(); }
            } else {
                var preview = document.getElementById('datePreview');
                preview.textContent = '⚠ 참여 아티스트 목록에서 날짜를 먼저 설정해주세요.';
                preview.style.color = 'var(--danger)';
                preview.style.fontWeight = '600';
                preview.style.borderColor = 'var(--danger)';
                preview.scrollIntoView({ behavior: 'smooth', block: 'center' });
            }
            return false;
        }
        var start = form.querySelector('#startTime').value;
        var end = form.querySelector('#endTime').value;
        if (start && end && start >= end && !isOvernight(start, end)) {
            var err = document.getElementById('timeError');
            err.style.display = 'block';
            document.getElementById('startTime').style.borderColor = 'var(--danger)';
            document.getElementById('endTime').style.borderColor = 'var(--danger)';
            document.getElementById('endTime').focus();
            return false;
        }
        return true;
    }

    function validateCustomTimetable(form) {
        var start = form.querySelector('[name="startTime"]').value;
        var end = form.querySelector('[name="endTime"]').value;
        if (start && end && start >= end && !isOvernight(start, end)) {
            var err = document.getElementById('timeError');
            if (err) err.style.display = 'block';
            return false;
        }
        return true;
    }

    function clearTimeError() {
        var err = document.getElementById('timeError');
        if (err) err.style.display = 'none';
        document.getElementById('startTime').style.borderColor = '';
        document.getElementById('endTime').style.borderColor = '';
    }

    // 선택한 아티스트의 등록된 출연일 목록 [{date, stage}] (이른 날짜순)
    function findArtistDays(artistName) {
        return Array.prototype.filter.call(
            document.querySelectorAll('#artistDays li'),
            function (li) { return li.getAttribute('data-artist') === artistName; }
        ).map(function (li) {
            return { date: li.getAttribute('data-date') || '', stage: li.getAttribute('data-stage') || '' };
        });
    }

    function applyStagePreview(stage) {
        document.getElementById('autoStageName').value = stage;
        var preview = document.getElementById('stagePreview');
        if (stage) {
            preview.textContent      = stage;
            preview.style.color      = 'var(--primary)';
            preview.style.fontWeight = '600';
        } else {
            preview.textContent      = '스테이지 미지정';
            preview.style.color      = 'var(--muted)';
            preview.style.fontWeight = 'normal';
        }
    }

    function applyDatePreview(date) {
        document.getElementById('autoFestivalDate').value = date;
        var preview = document.getElementById('datePreview');
        if (date) {
            preview.textContent       = date;
            preview.style.color       = 'var(--text)';
            preview.style.fontWeight  = '600';
            preview.style.borderColor = 'var(--border)';
        } else {
            preview.textContent       = '⚠ 참여 날짜 미설정 — 위 목록에서 날짜를 먼저 저장하세요.';
            preview.style.color       = 'var(--danger)';
            preview.style.fontWeight  = '500';
            preview.style.borderColor = 'var(--danger)';
        }
    }

    function applyDay(day) {
        applyStagePreview(day.stage);
        applyDatePreview(day.date);
    }

    // 출연일이 하루면 자동 입력하고, 여러 날이면 어느 날 공연인지 고르게 한다.
    // preferredDate가 출연일 중 하나면 그 날을 고른 상태로 둔다.
    function onArtistChange(select, preferredDate) {
        var hiddenNameInput = document.getElementById('artistNameHidden');
        if (hiddenNameInput) hiddenNameInput.value = select.value;
        select.style.borderColor = '';

        var days = findArtistDays(select.value);
        var dateSelect = document.getElementById('artistDateSelect');
        var multiDay = days.length > 1;
        dateSelect.replaceChildren.apply(dateSelect, days.map(function (day) {
            return new Option(day.date, day.date);
        }));
        var preferredIndex = days.findIndex(function (day) { return day.date === preferredDate; });
        dateSelect.selectedIndex = Math.max(preferredIndex, 0);
        dateSelect.hidden = !multiDay;
        document.getElementById('datePreview').hidden = multiDay;
        dateSelect.onchange = function () { applyDay(days[dateSelect.selectedIndex]); };
        applyDay(days[dateSelect.selectedIndex] || { date: '', stage: '' });
    }

    // 자동화 도구가 값만 바꾸면 change 이벤트가 나지 않아 숨은 칸이 비어 있을 수 있다.
    // 그래서 저장하는 순간의 선택값으로 아티스트·날짜·스테이지를 다시 채운다.
    function syncArtistSelection() {
        var select = document.getElementById('artistSelect');
        if (!select || !select.value) return;
        onArtistChange(select, document.getElementById('artistDateSelect').value);
    }

    /* ── 스테이지 색상 ── */
    var stageColors = [
        { bg: 'var(--primary)', light: '#eef2ff', border: '#c5d0fa' },
        { bg: '#e8590c', light: '#fff4e6', border: '#ffc9a0' },
        { bg: '#2b8a3e', light: '#ebfbee', border: '#b2f2bb' },
        { bg: '#be4bdb', light: '#f8f0fc', border: '#e599f7' },
        { bg: '#1098ad', light: '#e6fcf5', border: '#96f2d7' },
        { bg: '#f59f00', light: '#fff9db', border: '#ffe066' },
        { bg: '#d6336c', light: '#fff0f6', border: '#fcc2d7' },
        { bg: '#495057', light: '#f1f3f5', border: '#ced4da' },
    ];

    function applyStageRowStyle(row, c) {
        row.style.borderLeft      = '4px solid ' + c.bg;
        row.style.background      = c.light;
        row.style.borderColor     = c.border;
        row.style.borderLeftColor = c.bg;
        row.querySelector('.stage-order-num').style.background = c.bg;
    }

    function applyStageBadgeColors(colorMap) {
        document.querySelectorAll('.badge-stage[data-stage]').forEach(function (badge) {
            var c = colorMap[badge.getAttribute('data-stage')];
            if (c) {
                badge.style.background = c.bg;
                badge.style.color      = '#fff';
            } else {
                badge.style.background = '#e9ecef';
                badge.style.color      = '#495057';
            }
        });
    }

    (function applyStageColors() {
        var colorMap = {};
        document.querySelectorAll('.stage-row[data-stage]').forEach(function (row, i) {
            var name = row.getAttribute('data-stage');
            var c    = stageColors[i % stageColors.length];
            colorMap[name] = c;
            applyStageRowStyle(row, c);
        });
        applyStageBadgeColors(colorMap);
    })();

    /* ── 이벤트 리스너 ── */
    var artistSelect = document.getElementById('artistSelect');
    if (artistSelect) {
        artistSelect.addEventListener('change', function () {
            onArtistChange(this);
        });
    }

    var timetableForm = document.getElementById('timetable-add-form');
    if (timetableForm) {
        timetableForm.addEventListener('submit', function (e) {
            syncArtistSelection();
            var crewName = document.getElementById('crewNameInput');
            var hiddenName = document.getElementById('artistNameHidden');
            if (crewName && crewName.value.trim()) {
                // 크루명으로 아티스트명 덮어씀
                if (hiddenName) hiddenName.value = crewName.value.trim();
                // 크루 날짜로 autoFestivalDate 덮어씀
                var crewDate = document.getElementById('crewDateInput');
                if (crewDate && crewDate.value) {
                    document.getElementById('autoFestivalDate').value = crewDate.value;
                }
                // 크루 스테이지로 autoStageName 덮어씀
                var crewStage = document.getElementById('crewStageInput');
                if (crewStage && crewStage.value) {
                    document.getElementById('autoStageName').value = crewStage.value;
                }
            }
            if (!validateTimetable(this)) e.preventDefault();
        });
    }

    var opsForm = document.getElementById('ops-add-form');
    if (opsForm) {
        opsForm.addEventListener('submit', function (e) {
            if (!validateCustomTimetable(this)) e.preventDefault();
        });
    }

    var startTime = document.getElementById('startTime');
    var endTime   = document.getElementById('endTime');
    if (startTime) startTime.addEventListener('input', clearTimeError);
    if (endTime)   endTime.addEventListener('input', clearTimeError);

    /* ── 타임테이블 수정 모달 ── */
    function onTtEditArtistChange(select) {
        var nameInput = document.getElementById('tt-edit-artistName');
        if (select.value === '__direct__') {
            nameInput.style.display = 'block';
            nameInput.value = '';
            nameInput.focus();
        } else {
            nameInput.style.display = 'none';
            nameInput.value = select.value;
        }
    }

    function openTimetableEdit(btn) {
        var modal = document.getElementById('tt-edit-modal');
        var form  = document.getElementById('tt-edit-form');
        var festivalId  = btn.getAttribute('data-festival');
        var entryId     = btn.getAttribute('data-id');
        var artistName  = btn.getAttribute('data-artist') || '';
        var color       = btn.getAttribute('data-color') || '';

        form.action = '/admin/festivals/' + festivalId + '/timetable/' + entryId + '/update';
        document.getElementById('tt-edit-date').value      = btn.getAttribute('data-date')  || '';
        document.getElementById('tt-edit-start').value     = btn.getAttribute('data-start') || '';
        document.getElementById('tt-edit-end').value       = btn.getAttribute('data-end')   || '';
        document.getElementById('tt-edit-stageName').value = btn.getAttribute('data-stage') || '';
        document.getElementById('tt-edit-time-error').style.display = 'none';
        applyColorPicker('tt-edit-color-value', color);

        var select    = document.getElementById('tt-edit-artistSelect');
        var nameInput = document.getElementById('tt-edit-artistName');

        if (select) {
            var found = false;
            for (var i = 0; i < select.options.length; i++) {
                if (select.options[i].value !== '__direct__' && select.options[i].value === artistName) {
                    select.selectedIndex = i;
                    nameInput.value = artistName;
                    nameInput.style.display = 'none';
                    found = true;
                    break;
                }
            }
            if (!found) {
                for (var j = 0; j < select.options.length; j++) {
                    if (select.options[j].value === '__direct__') { select.selectedIndex = j; break; }
                }
                nameInput.value = artistName;
                nameInput.style.display = 'block';
            }
        } else {
            nameInput.value = artistName;
            nameInput.style.display = 'block';
        }

        var memberIdsStr = btn.getAttribute('data-member-ids') || '';
        var memberIds = memberIdsStr ? memberIdsStr.split(',').map(Number).filter(Boolean) : [];
        document.querySelectorAll('.tt-edit-member-cb').forEach(function (cb) {
            cb.checked = memberIds.includes(parseInt(cb.value));
        });

        modal.style.display = 'flex';
    }

    function closeTimetableEdit() {
        document.getElementById('tt-edit-modal').style.display = 'none';
    }

    document.getElementById('tt-edit-modal').addEventListener('click', function (e) {
        if (e.target === this) closeTimetableEdit();
    });

    // 자동화 도구가 아티스트 선택값만 바꾸면 change 이벤트가 나지 않아 전송되는 이름 칸이 옛 값으로 남는다.
    // 저장하는 순간의 선택값으로 다시 채운다("직접 입력"이면 입력한 글자를 그대로 둔다).
    function syncTtEditArtistName() {
        var select = document.getElementById('tt-edit-artistSelect');
        if (select && select.value !== '__direct__') document.getElementById('tt-edit-artistName').value = select.value;
    }

    document.getElementById('tt-edit-form').addEventListener('submit', function (e) {
        syncTtEditArtistName();
        var start = document.getElementById('tt-edit-start').value;
        var end   = document.getElementById('tt-edit-end').value;
        if (start && end && start >= end && !isOvernight(start, end)) {
            document.getElementById('tt-edit-time-error').style.display = 'block';
            e.preventDefault();
        }
    });

    document.getElementById('tt-edit-start').addEventListener('input', function () {
        document.getElementById('tt-edit-time-error').style.display = 'none';
    });
    document.getElementById('tt-edit-end').addEventListener('input', function () {
        document.getElementById('tt-edit-time-error').style.display = 'none';
    });

    // ── 색상 피커 공통 유틸 ──────────────────────────────────────

    // targetId: hidden input ID, color: 색상값 (빈 문자열 = 없음)
    function applyColorPicker(targetId, color) {
        var hidden = document.getElementById(targetId);
        if (!hidden) return;
        hidden.value = color || '';

        var container = hidden.closest('.color-picker-row, .ops-color-section, div');
        if (!container) return;
        var swatches = container.querySelectorAll('.color-swatch');
        var customLabel = container.querySelector('.color-custom-label');
        var customInput = container.querySelector('.color-custom-input');

        swatches.forEach(function (s) {
            s.classList.remove('active');
            s.setAttribute('aria-pressed', 'false');
        });
        if (customLabel) customLabel.classList.remove('active');

        var matched = false;
        swatches.forEach(function (s) {
            if (s.getAttribute('data-color') === color) {
                s.classList.add('active');
                s.setAttribute('aria-pressed', 'true');
                matched = true;
            }
        });
        if (!matched && color && customInput) {
            customInput.value = color;
            if (customLabel) customLabel.classList.add('active');
        }
        if (!color) {
            // '없음' 스와치 활성화 (data-color="" 인 첫 번째 버튼)
            var none = container.querySelector('.color-swatch[data-color=""]');
            if (none) {
                none.classList.add('active');
                none.setAttribute('aria-pressed', 'true');
            }
        }
    }

    document.addEventListener('click', function (e) {
        var swatch = e.target.closest('.color-swatch');
        if (!swatch) return;
        var targetId = swatch.getAttribute('data-target');
        var color    = swatch.getAttribute('data-color') || '';
        applyColorPicker(targetId, color);
    });

    document.addEventListener('input', function (e) {
        if (!e.target.classList.contains('color-custom-input')) return;
        var targetId = e.target.getAttribute('data-target');
        applyColorPicker(targetId, e.target.value);
    });

    window.openTimetableEdit     = openTimetableEdit;
    window.closeTimetableEdit    = closeTimetableEdit;
    window.onTtEditArtistChange  = onTtEditArtistChange;
})();
