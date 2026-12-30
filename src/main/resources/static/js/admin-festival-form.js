(function () {
    var map, marker, geocoder;
    // 검색 결과를 몇 개까지 보여줄지 — 'DDP'처럼 엉뚱한 장소가 앞에 섞여 나와도 맞는 곳을 고를 수 있을 만큼
    var MAX_RESULTS = 7;
    var latInput = document.getElementById('latInput');
    var lngInput = document.getElementById('lngInput');
    var resultList = document.getElementById('place-results');
    var selectedLabel = document.getElementById('place-selected');
    var addrErr = document.getElementById('addr-search-error');
    var NO_RESULT_MESSAGE = addrErr ? addrErr.textContent : '';

    // appkey 미설정 또는 카카오 개발자 콘솔에 현재 접속 도메인이 플랫폼(Web)으로
    // 등록되어 있지 않으면 SDK 스크립트가 window.kakao를 정의하지 못한 채 끝난다 —
    // 그 상태로 kakao.maps.load()를 호출하면 전체 폼 스크립트가 죽으므로 방어한다.
    // 이때도 위도·경도 칸에 직접 입력할 수 있다.
    var kakaoAvailable = typeof kakao !== 'undefined' && !!kakao.maps;
    if (!kakaoAvailable) {
        console.error('[Kakao Maps] SDK 로드 실패 — appkey 또는 카카오 개발자 콘솔의 Web 플랫폼 도메인 등록을 확인하세요.');
        var mapEl = document.getElementById('kakaoMap');
        if (mapEl) mapEl.textContent = '지도를 불러올 수 없습니다. 위도·경도를 직접 입력할 수 있습니다.';
    } else {
        kakao.maps.load(function () {
            var container = document.getElementById('kakaoMap');
            // 저장된(또는 오류로 다시 그린 폼에 남은) 좌표가 있으면 그 위치에 마커를 찍고 시작한다
            var saved = currentCoordinates();
            var options = {
                center: saved ? new kakao.maps.LatLng(saved.lat, saved.lng) : new kakao.maps.LatLng(37.5665, 126.9780),
                level: 5
            };
            map = new kakao.maps.Map(container, options);
            marker = new kakao.maps.Marker({ position: options.center, map: saved ? map : null });
            geocoder = new kakao.maps.services.Geocoder();

            kakao.maps.event.addListener(map, 'click', function (mouseEvent) {
                var lat = mouseEvent.latLng.getLat();
                var lng = mouseEvent.latLng.getLng();
                setCoordinates(lat, lng);
                showSelected('지도에서 고른 위치', lat, lng);
                geocoder.coord2Address(lng, lat, function (result, status) {
                    if (status !== kakao.maps.services.Status.OK) return;
                    var addr = result[0].road_address
                        ? result[0].road_address.address_name
                        : result[0].address.address_name;
                    showSelected(addr, lat, lng);
                    fillLocationIfEmpty(addr);
                });
            });
        });
    }

    // 위도·경도 칸의 값 — 둘 다 숫자일 때만
    function currentCoordinates() {
        var lat = parseFloat(latInput.value);
        var lng = parseFloat(lngInput.value);
        return isNaN(lat) || isNaN(lng) ? null : { lat: lat, lng: lng };
    }

    function moveMarker(lat, lng) {
        if (!map) return;
        var pos = new kakao.maps.LatLng(lat, lng);
        marker.setPosition(pos);
        marker.setMap(map);
        map.setCenter(pos);
    }

    function setCoordinates(lat, lng) {
        latInput.value = lat;
        lngInput.value = lng;
        moveMarker(lat, lng);
    }

    // 고른 위치를 글자로도 보여준다 — 지도 그림만으로는 엉뚱한 장소를 알아보기 어렵다.
    // 장소명은 외부 검색 결과라 textContent로만 넣는다.
    function showSelected(label, lat, lng) {
        if (!selectedLabel) return;
        selectedLabel.textContent = '선택한 위치: ' + label + ' (' + lat + ', ' + lng + ') ';
        var link = document.createElement('a');
        link.href = 'https://map.kakao.com/link/map/' + encodeURIComponent(label) + ',' + lat + ',' + lng;
        link.target = '_blank';
        link.rel = 'noopener';
        link.textContent = '카카오맵에서 확인';
        selectedLabel.appendChild(link);
    }

    // 지도 클릭·장소 검색은 좌표를 찍는 도구라, 이미 적힌 장소명은 덮어쓰지 않는다.
    // "장소" 칸이 비어 있을 때만 고른 이름(주소)을 채워 준다.
    function fillLocationIfEmpty(name) {
        var input = document.getElementById('locationInput');
        if (input && !input.value.trim()) input.value = name;
    }

    function showError(message) {
        if (!addrErr) return;
        addrErr.textContent = message;
        addrErr.style.display = 'block';
    }

    function hideError() {
        if (addrErr) addrErr.style.display = 'none';
    }

    function selectPlace(place, fromSearchBox) {
        setCoordinates(place.lat, place.lng);
        showSelected(place.name, place.lat, place.lng);
        if (fromSearchBox) fillLocationIfEmpty(place.name);
        Array.prototype.forEach.call(resultList.querySelectorAll('button'), function (button) {
            button.setAttribute('aria-pressed', button.dataset.index === String(place.index) ? 'true' : 'false');
        });
    }

    // 검색 결과를 이름·주소·분류로 보여주고 고르게 한다
    function showResults(places, fromSearchBox) {
        resultList.innerHTML = '';
        places.forEach(function (place) {
            var button = document.createElement('button');
            button.type = 'button';
            button.dataset.index = String(place.index);
            button.setAttribute('aria-pressed', 'false');
            button.setAttribute('aria-label', place.name + ' 선택 — ' + place.address);
            var name = document.createElement('span');
            name.className = 'place-name';
            name.textContent = place.name;
            var meta = document.createElement('span');
            meta.className = 'place-meta';
            meta.textContent = [place.address, place.category].filter(Boolean).join(' · ');
            button.appendChild(name);
            button.appendChild(meta);
            button.addEventListener('click', function () { selectPlace(place, fromSearchBox); });
            var item = document.createElement('li');
            item.appendChild(button);
            resultList.appendChild(item);
        });
        resultList.hidden = places.length === 0;
    }

    function fromKeywordResult(data) {
        return data.slice(0, MAX_RESULTS).map(function (place, index) {
            return {
                index: index,
                name: place.place_name,
                address: place.road_address_name || place.address_name,
                category: place.category_group_name || place.category_name,
                lat: parseFloat(place.y),
                lng: parseFloat(place.x)
            };
        });
    }

    function fromAddressResult(data) {
        return data.slice(0, MAX_RESULTS).map(function (addr, index) {
            return {
                index: index,
                name: addr.address_name,
                address: addr.road_address ? addr.road_address.address_name : addr.address_name,
                category: '주소',
                lat: parseFloat(addr.y),
                lng: parseFloat(addr.x)
            };
        });
    }

    // 결과가 하나면 바로 고르고, 여럿이면 목록만 보여주고 고르기를 기다린다 —
    // 첫 결과를 그대로 찍으면 이름이 비슷한 엉뚱한 장소가 좌표로 들어간다.
    function handleResults(places, fromSearchBox) {
        hideError();
        showResults(places, fromSearchBox);
        if (places.length === 1) {
            selectPlace(places[0], fromSearchBox);
        } else if (selectedLabel) {
            selectedLabel.textContent = '검색 결과 ' + places.length + '개 — 이름·주소를 보고 맞는 장소를 고르세요.';
        }
    }

    // keyword로 장소를, 없으면 주소를 찾는다.
    // fromSearchBox가 true면 검색창에서 부른 것이다 — 못 찾으면 안내를 띄운다.
    // false면 "장소" 칸 자동 보완이라 실패해도 조용히 넘어간다(자유 텍스트라 실패가 흔하다).
    function searchPlaces(keyword, fromSearchBox) {
        if (!keyword) return;
        if (!kakaoAvailable) {
            if (fromSearchBox) showError('지도 서비스를 불러오지 못해 검색할 수 없습니다. 위도·경도를 직접 입력해주세요.');
            return;
        }
        new kakao.maps.services.Places().keywordSearch(keyword, function (data, status) {
            if (status === kakao.maps.services.Status.OK) {
                handleResults(fromKeywordResult(data), fromSearchBox);
                return;
            }
            geocoder.addressSearch(keyword, function (result, addrStatus) {
                if (addrStatus === kakao.maps.services.Status.OK) {
                    handleResults(fromAddressResult(result), fromSearchBox);
                } else if (fromSearchBox) {
                    showResults([], fromSearchBox);
                    showError(NO_RESULT_MESSAGE);
                }
            });
        });
    }

    function searchAddress() {
        var keyword = document.getElementById('addrSearch').value.trim();
        if (keyword) searchPlaces(keyword, true);
    }

    document.getElementById('addrSearch').addEventListener('keydown', function (e) {
        if (e.key === 'Enter') { e.preventDefault(); searchAddress(); }
    });

    document.getElementById('addr-search-btn').addEventListener('click', searchAddress);

    // 위도·경도를 직접 고치면 지도 마커도 옮긴다
    [latInput, lngInput].forEach(function (input) {
        input.addEventListener('change', function () {
            var coordinates = currentCoordinates();
            if (!coordinates) return;
            moveMarker(coordinates.lat, coordinates.lng);
            showSelected('직접 입력한 좌표', coordinates.lat, coordinates.lng);
        });
    });

    // 저장된 좌표는 지도가 없어도 글자·링크로 확인할 수 있게 처음부터 보여준다
    var initial = currentCoordinates();
    if (initial) {
        var locationValue = (document.getElementById('locationInput') || {}).value;
        showSelected(locationValue || '저장된 좌표', initial.lat, initial.lng);
    }

    // 장소 칸에 직접 입력한 텍스트로도 좌표를 찾는다 — 이미 좌표가 있으면 덮어쓰지 않는다.
    // 결과가 하나일 때만 바로 채우고, 여럿이면 목록을 보여준다.
    var locationInput = document.getElementById('locationInput');
    if (locationInput) {
        locationInput.addEventListener('blur', function () {
            if (currentCoordinates()) return;
            searchPlaces(this.value.trim(), false);
        });
    }

    function filterArtists(query) {
        var q = query.toLowerCase();
        document.querySelectorAll('#artistList .artist-item').forEach(function (item) {
            item.style.display = item.dataset.name.includes(q) || (item.dataset.nameEn || '').includes(q) || (item.dataset.aliases || '').includes(q) ? '' : 'none';
        });
    }

    var startDateInput = document.getElementById('startDate');
    var endDateInput   = document.getElementById('endDate');
    if (startDateInput && endDateInput) {
        startDateInput.addEventListener('change', function () {
            var val = this.value;
            endDateInput.min = val;
            if (!endDateInput.value || endDateInput.value < val) {
                endDateInput.value = val;
            }
        });
    }

    // 고른 기간을 요일·일수와 함께 글자로 보여준다 — 날짜 칸만 보고는 한 달짜리 기간이나 열흘 어긋난 날짜를 놓치기 쉽다.
    // 서버도 저장 전에 긴 기간을 확인받는다(FestivalEntryWarningService.LONG_PERIOD_DAYS와 같은 값).
    var LONG_PERIOD_DAYS = 10;
    var WEEKDAYS = ['일', '월', '화', '수', '목', '금', '토'];
    var periodSummary = document.getElementById('period-summary');

    function parseDate(value) {
        var parts = (value || '').split('-');
        if (parts.length !== 3) return null;
        var date = new Date(Number(parts[0]), Number(parts[1]) - 1, Number(parts[2]));
        return isNaN(date.getTime()) ? null : date;
    }

    function describeDate(date) {
        return date.getFullYear() + '년 ' + (date.getMonth() + 1) + '월 ' + date.getDate() + '일(' + WEEKDAYS[date.getDay()] + ')';
    }

    function updatePeriodSummary() {
        if (!periodSummary || !startDateInput || !endDateInput) return;
        var start = parseDate(startDateInput.value);
        var end = parseDate(endDateInput.value);
        periodSummary.classList.remove('period-summary-long');
        if (!start) { periodSummary.textContent = ''; return; }
        if (!end || end < start) { periodSummary.textContent = describeDate(start) + ' 시작'; return; }
        var days = Math.round((end - start) / 86400000) + 1;
        var text = days === 1 ? describeDate(start) + ' 하루'
            : describeDate(start) + ' ~ ' + describeDate(end) + ', ' + days + '일';
        if (days > LONG_PERIOD_DAYS) {
            text += ' — 기간이 깁니다. 날짜를 다시 확인해주세요.';
            periodSummary.classList.add('period-summary-long');
        }
        periodSummary.textContent = text;
    }

    if (startDateInput && endDateInput) {
        startDateInput.addEventListener('change', updatePeriodSummary);
        endDateInput.addEventListener('change', updatePeriodSummary);
        updatePeriodSummary();
    }

    // 값만 채우고 change 이벤트가 나지 않은 경우를 위해 저장 시점에 종료일을 다시 확인한다
    var festivalForm = startDateInput && startDateInput.form;
    if (festivalForm && endDateInput) {
        festivalForm.addEventListener('submit', function () {
            var start = startDateInput.value;
            if (start && (!endDateInput.value || endDateInput.value < start)) endDateInput.value = start;
        });
    }

    var artistSearchInput = document.getElementById('artistSearch');
    if (artistSearchInput) {
        artistSearchInput.addEventListener('input', function () {
            filterArtists(this.value);
        });
    }

    document.querySelectorAll('[required]').forEach(function (field) {
        field.addEventListener('invalid', function () {
            var err = this.parentElement.querySelector('.field-error');
            if (err) err.style.display = 'block';
            this.style.borderColor = 'var(--danger)';
        });
        field.addEventListener('input', function () {
            if (this.value.trim()) {
                var err = this.parentElement.querySelector('.field-error');
                if (err) err.style.display = 'none';
                this.style.borderColor = '';
            }
        });
        field.addEventListener('change', function () {
            if (this.value) {
                var err = this.parentElement.querySelector('.field-error');
                if (err) err.style.display = 'none';
                this.style.borderColor = '';
            }
        });
    });
})();
