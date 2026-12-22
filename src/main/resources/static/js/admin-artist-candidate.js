/* 후보 아티스트 상세 화면 — "다른 아티스트 찾기"로 병합할 아티스트를 이름으로 검색해 고른다. */
(function () {
    function byId(id) { return document.getElementById(id); }

    function initMergeArtist(options) {
        var form = byId('merge-artist-form');
        if (!form) return; // 이미 등록된 후보는 병합 영역이 없다
        var error = byId('merge-artist-error');
        var combobox = new window.AdminSearchCombobox({
            elId: 'merge-artist-combobox',
            label: '병합할 아티스트',
            placeholder: '아티스트 이름으로 검색...',
            searchText: function (a) {
                return (a.name + ' ' + (a.nameEn || '') + ' ' + (a.aliases || []).join(' ')).toLowerCase();
            },
            renderLabel: function (a) { return a.name + (a.nameEn ? ' (' + a.nameEn + ')' : ''); }
        });
        combobox.populate(options.artists || []);
        combobox.addEventListener('change', function () { error.style.display = 'none'; });

        // 폼에 직접 걸어 document의 data-confirm 처리(admin-confirm.js)보다 먼저 확인한다
        form.addEventListener('submit', function (e) {
            if (!combobox.value) {
                e.preventDefault();
                e.stopPropagation();
                combobox.setError(true);
                error.style.display = 'block';
                return;
            }
            byId('merge-artist-id').value = combobox.value;
        });
    }

    window.AdminArtistCandidate = { initMergeArtist: initMergeArtist };
})();
