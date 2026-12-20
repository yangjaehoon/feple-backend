(function () {
    var nextId = 0;

    /**
     * 이름으로 검색해 하나를 고르는 콤보박스. 화면 낭독기·AI 브라우저도 항목을 읽고 고를 수 있도록
     * WAI-ARIA combobox 역할과 키보드 조작(위/아래/Enter/Escape)을 함께 제공한다.
     *
     * options: { elId, label, placeholder, searchText(item) → 소문자 검색 대상, renderLabel(item) → 표시 문자열 }
     */
    function SearchCombobox(options) {
        this._options = options;
        this._items = [];
        this._visibleItems = [];
        this._value = '';
        this._activeIndex = -1;
        this._changeHandlers = [];
        this._buildElements();
        this._bindEvents();
    }

    SearchCombobox.prototype._buildElements = function () {
        var listId = 'search-combobox-list-' + (nextId++);

        this._root = document.getElementById(this._options.elId);
        this._root.classList.add('fest-combobox');

        this._input = document.createElement('input');
        this._input.type = 'text';
        this._input.className = 'fest-cb-input';
        this._input.placeholder = this._options.placeholder;
        this._input.autocomplete = 'off';
        this._input.setAttribute('role', 'combobox');
        this._input.setAttribute('aria-label', this._options.label);
        this._input.setAttribute('aria-autocomplete', 'list');
        this._input.setAttribute('aria-controls', listId);
        this._input.setAttribute('aria-expanded', 'false');

        this._dropdown = document.createElement('div');
        this._dropdown.className = 'fest-cb-dropdown';
        this._dropdown.id = listId;
        this._dropdown.setAttribute('role', 'listbox');
        this._dropdown.setAttribute('aria-label', this._options.label);

        this._root.appendChild(this._input);
        this._root.appendChild(this._dropdown);
    };

    SearchCombobox.prototype._bindEvents = function () {
        var self = this;
        this._input.addEventListener('input', function () { self._value = ''; self._open(); });
        this._input.addEventListener('focus', function () { self._open(); });
        this._input.addEventListener('click', function () { self._open(); });
        this._input.addEventListener('keydown', function (e) { self._onKeydown(e); });
        // 항목을 눌러도 입력칸이 포커스를 잃지 않게 한다. 선택 자체는 click에서 처리해야
        // 마우스 이벤트 없이 click만 보내는 도구(화면 낭독기, AI 브라우저)로도 고를 수 있다.
        this._dropdown.addEventListener('mousedown', function (e) { e.preventDefault(); });
        document.addEventListener('mousedown', function (e) {
            if (!self._root.contains(e.target)) self._close();
        });
    };

    SearchCombobox.prototype._onKeydown = function (e) {
        if (e.isComposing) return; // 한글 조합 중의 Enter/방향키는 입력기에 맡긴다
        if (e.key === 'Escape') { this._close(); this._input.blur(); return; }
        if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
            e.preventDefault();
            this._moveActive(e.key === 'ArrowDown' ? 1 : -1);
            return;
        }
        if (e.key === 'Enter' && this._isOpen()) {
            e.preventDefault();
            var item = this._visibleItems[this._activeIndex];
            if (item) this._select(item);
        }
    };

    SearchCombobox.prototype._moveActive = function (step) {
        if (!this._isOpen()) this._open();
        var count = this._visibleItems.length;
        if (count === 0) return;
        var isFirstMove = this._activeIndex === -1;
        this._activeIndex = isFirstMove && step < 0 ? count - 1 : (this._activeIndex + step + count) % count;
        var options = this._dropdown.querySelectorAll('.fest-cb-item');
        options.forEach(function (option) { option.classList.remove('active'); });
        var active = options[this._activeIndex];
        active.classList.add('active');
        active.scrollIntoView({ block: 'nearest' });
        this._input.setAttribute('aria-activedescendant', active.id);
    };

    SearchCombobox.prototype._render = function () {
        var self = this;
        var query = this._input.value.trim().toLowerCase();
        // 이미 고른 상태에서 다시 열면 입력칸에 선택한 이름이 들어 있다 — 전체 목록을 보여줘 바꿔 고를 수 있게 한다
        this._visibleItems = query && !this._value
            ? this._items.filter(function (item) { return self._options.searchText(item).indexOf(query) !== -1; })
            : this._items;
        this._activeIndex = -1;
        this._input.removeAttribute('aria-activedescendant');
        this._dropdown.replaceChildren.apply(this._dropdown, this._visibleItems.length === 0
            ? [this._createEmptyMessage()]
            : this._visibleItems.map(function (item, index) { return self._createOption(item, index); }));
    };

    SearchCombobox.prototype._createEmptyMessage = function () {
        var empty = document.createElement('div');
        empty.className = 'fest-cb-empty';
        empty.textContent = '검색 결과가 없습니다.';
        return empty;
    };

    SearchCombobox.prototype._createOption = function (item, index) {
        var self = this;
        var selected = String(item.id) === this._value;
        var option = document.createElement('div');
        option.id = this._dropdown.id + '-option-' + index;
        option.className = 'fest-cb-item' + (selected ? ' selected' : '');
        option.setAttribute('role', 'option');
        option.setAttribute('aria-selected', String(selected));
        option.textContent = this._options.renderLabel(item);
        option.addEventListener('click', function () { self._select(item); });
        return option;
    };

    SearchCombobox.prototype._select = function (item) {
        this._value = String(item.id);
        this._input.value = this._options.renderLabel(item);
        this._close();
        this.setError(false);
        var value = this._value;
        this._changeHandlers.forEach(function (handler) { handler.call({ value: value }); });
    };

    SearchCombobox.prototype._isOpen = function () {
        return this._dropdown.classList.contains('open');
    };

    SearchCombobox.prototype._open = function () {
        this._render();
        this._dropdown.classList.add('open');
        this._input.setAttribute('aria-expanded', 'true');
    };

    SearchCombobox.prototype._close = function () {
        this._dropdown.classList.remove('open');
        this._input.setAttribute('aria-expanded', 'false');
        this._input.removeAttribute('aria-activedescendant');
    };

    SearchCombobox.prototype.populate = function (items) {
        this._items = items;
        if (this._isOpen()) this._render(); // 목록을 받기 전에 이미 열어 둔 경우
    };

    SearchCombobox.prototype.reset = function () {
        this._value = '';
        this._input.value = '';
        this._close();
        this.setError(false);
    };

    SearchCombobox.prototype.focus = function () { this._input.focus(); };

    SearchCombobox.prototype.setError = function (hasError) {
        this._root.classList.toggle('select-error', hasError);
        this._input.setAttribute('aria-invalid', String(hasError));
    };

    SearchCombobox.prototype.addEventListener = function (type, handler) {
        if (type === 'change') this._changeHandlers.push(handler);
    };

    Object.defineProperty(SearchCombobox.prototype, 'value', {
        get: function () { return this._value; }
    });

    window.AdminSearchCombobox = SearchCombobox;
})();
