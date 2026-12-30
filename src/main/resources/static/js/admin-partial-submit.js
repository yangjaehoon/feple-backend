// 수정 폼에서 처음 값과 달라진 칸만 보낸다.
// 서버(AdminFormBinder.bindSentFields)는 요청에 들어 있는 칸만 바꾸므로, 손대지 않은 칸 — 특히 긴 설명 — 을
// 다시 보내다 내용이 바뀌는 사고를 막는다. disabled인 입력칸은 브라우저가 전송하지 않는다.
//
// <form data-partial-fields="title,description,genres" data-resend-fields="endDate">
//  - data-partial-fields: 바뀐 경우에만 보낼 칸 이름. 체크박스 묶음은 "_이름" 표시 칸도 함께 다룬다.
//  - data-resend-fields: 바뀌지 않았어도 항상 보낼 칸. 검증 오류로 폼을 다시 그리면 방금 고친 값이 화면의
//    처음 값이 되므로, 서버가 직전에 보낸 칸을 여기에 넣어 다음 제출에서 빠지지 않게 한다.
(function () {
    var SEPARATOR = '\u0001';

    function splitList(text) {
        return (text || '').split(',').filter(function (name) { return name.length > 0; });
    }

    // 값 칸과 체크박스 묶음의 "_이름" 표시 칸
    function controlsOf(form, name) {
        return Array.prototype.filter.call(form.elements, function (el) {
            return el.name === name || el.name === '_' + name;
        });
    }

    // 칸의 현재 값 — 체크박스·라디오는 체크된 값들, 나머지는 value
    function snapshot(form, name) {
        return controlsOf(form, name)
            .filter(function (el) { return el.name === name; })
            .map(function (el) {
                if (el.type === 'checkbox' || el.type === 'radio') return el.checked ? el.value : '';
                return el.value;
            })
            .join(SEPARATOR);
    }

    function enable(elements) {
        elements.forEach(function (el) { el.disabled = false; });
        elements.length = 0;
    }

    document.querySelectorAll('form[data-partial-fields]').forEach(function (form) {
        var fields = splitList(form.dataset.partialFields);
        var resend = splitList(form.dataset.resendFields);
        var initial = {};
        var disabledByUs = [];
        fields.forEach(function (name) { initial[name] = snapshot(form, name); });

        // 다른 submit 핸들러(종료일 자동 보정 등)가 값을 고친 뒤에 비교하도록 이 스크립트를 마지막에 불러온다
        form.addEventListener('submit', function (e) {
            fields.forEach(function (name) {
                if (resend.indexOf(name) >= 0 || snapshot(form, name) !== initial[name]) return;
                controlsOf(form, name).forEach(function (el) {
                    if (el.disabled) return;
                    el.disabled = true;
                    disabledByUs.push(el);
                });
            });
            // 다른 핸들러가 제출을 막았으면(검증 실패·확인 취소) 계속 고칠 수 있게 되돌린다
            setTimeout(function () {
                if (e.defaultPrevented) enable(disabledByUs);
            }, 0);
        });

        // 뒤로 가기로 돌아온 페이지(bfcache)에 잠긴 칸이 남지 않게 한다
        window.addEventListener('pageshow', function () { enable(disabledByUs); });
    });
})();
