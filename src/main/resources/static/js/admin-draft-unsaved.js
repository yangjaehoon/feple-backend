/*
 * 세션이 만료돼 저장 요청이 로그인 화면(unsaved=true)으로 튕겼을 때만 불러온다.
 * admin-form-draft.js는 제출할 때 임시 저장에 "제출함" 표시를 남기고 다음에 폼을 열면 지우는데,
 * 이 경우에는 저장되지 않았으므로 방금 제출한 임시 저장의 표시를 거둬 다시 로그인한 뒤 불러올 수 있게 한다.
 * 튕긴 요청은 가장 최근의 제출 하나뿐이다 — 그 전에 다른 폼에서 성공한 제출까지 되살리면 이미 저장한 값을
 * 다시 넣으라고 권하게 된다.
 */
(function () {
    var STORAGE_PREFIX = 'feple-admin-draft:';
    var RECENT_MS = 30 * 60 * 1000; // 오래전 제출은 튕긴 요청일 수 없다
    try {
        var storage = window.localStorage;
        var latestKey = null;
        var latestDraft = null;
        for (var i = 0; i < storage.length; i++) {
            var key = storage.key(i);
            if (!key || key.indexOf(STORAGE_PREFIX) !== 0) continue;
            var draft = JSON.parse(storage.getItem(key));
            if (!draft || !draft.submittedAt || Date.now() - draft.submittedAt > RECENT_MS) continue;
            if (!latestDraft || draft.submittedAt > latestDraft.submittedAt) {
                latestKey = key;
                latestDraft = draft;
            }
        }
        if (latestDraft) {
            delete latestDraft.submittedAt;
            storage.setItem(latestKey, JSON.stringify(latestDraft));
        }
    } catch (e) {
        // 저장소를 쓸 수 없으면 되살리지 않는다(로그인에는 영향 없음)
    }
})();
