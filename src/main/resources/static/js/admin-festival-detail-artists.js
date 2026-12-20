(function () {
    var form = document.getElementById('batch-edit-form');
    var template = document.getElementById('lineup-day-template');
    if (!form || !template) return;

    // 오류 표시가 남아 있으면 브라우저가 submit 자체를 막으므로, 행이 바뀔 때마다 지운다.
    function clearDuplicateError() {
        form.querySelectorAll('[name="performanceDates"]').forEach(function (input) { input.setCustomValidity(''); });
    }

    function addDay(button) {
        var row = template.content.querySelector('.lineup-day').cloneNode(true);
        row.querySelector('[name="afIds"]').value = button.closest('.lineup-days').dataset.afId;
        button.before(row);
        row.querySelector('[name="performanceDates"]').focus();
    }

    // 마지막 한 행까지 지우면 서버에 이 아티스트가 전송되지 않아 저장해도 바뀌지 않는다.
    // 그래서 마지막 행은 남기고 날짜만 비워 "날짜 미정"으로 저장되게 한다.
    function removeDay(button) {
        var row = button.closest('.lineup-day');
        if (row.parentElement.querySelectorAll('.lineup-day').length > 1) {
            row.remove();
        } else {
            row.querySelector('[name="performanceDates"]').value = '';
        }
        clearDuplicateError();
    }

    form.addEventListener('click', function (e) {
        var addButton = e.target.closest('.lineup-day-add');
        var removeButton = e.target.closest('.lineup-day-remove');
        if (addButton) addDay(addButton);
        if (removeButton) removeDay(removeButton);
    });

    // 같은 아티스트에 같은 날짜를 두 번 입력하면 서버가 거부하므로 저장 전에 알려준다.
    form.addEventListener('submit', function (e) {
        var duplicated = Array.prototype.find.call(form.querySelectorAll('.lineup-days'), function (cell) {
            var dates = Array.prototype.map.call(
                cell.querySelectorAll('[name="performanceDates"]'), function (input) { return input.value; }
            ).filter(Boolean);
            return new Set(dates).size !== dates.length;
        });
        if (!duplicated) return;
        e.preventDefault();
        var input = duplicated.querySelector('.lineup-day:last-of-type [name="performanceDates"]');
        input.setCustomValidity('같은 날짜가 두 번 입력되었습니다.');
        input.reportValidity();
    });

    form.addEventListener('input', clearDuplicateError);
})();
