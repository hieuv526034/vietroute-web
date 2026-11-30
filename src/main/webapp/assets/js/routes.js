/* Mẫu tuyến dùng capability + scope backend, giữ draft/version khi lỗi; không tính tồn chỗ ở trình duyệt. */
(() => {
    'use strict';
    const root = document.getElementById('route-workspace');
    if (!root) return;
    const node = (id) => document.getElementById(id);
    const { api, mutate, feedback, failure } = window.VietRoute;
    const tables = window.VietRouteTable,
        labels = root.dataset,
        path = '/api/v1/admin/routes';
    const form = node('route-form'),
        search = node('route-search');
    let busy = false,
        selected = null,
        readOnly = false,
        capability = { targets: [] };
    const modal = window.VietRouteUI.modal('route-dialog', { busy: () => busy });
    const tabs = window.VietRouteUI.tabs(node('route-tabs'));
    const pager = tables.pager('route', { busy: () => busy, onChange: (query) => perform(() => load(query)) });
    const locations = new Map();
    let provinces = [];
    const english = document.documentElement.lang.startsWith('en');
    const can = (method, suffix = '') => capability.targets.includes(`${method} ${path}${suffix}`);
    const text = (tag, value) => {
        const item = document.createElement(tag);
        item.textContent = String(value ?? '');
        return item;
    };
    const option = (value, label) => {
        const item = text('option', label);
        item.value = String(value);
        return item;
    };
    // Lookup công khai đã dịch trường name; điểm snapshot vẫn giữ cặp tên vi/en.
    const placeLabel = (item) =>
        `${item.code ? `${item.code} · ` : ''}${item.name ?? (english ? item.nameEn : item.nameVi) ?? ''}`;
    const empty = (message) => {
        const row = text('tr', ''),
            cell = text('td', message);
        cell.colSpan = 6;
        row.append(cell);
        node('route-body').replaceChildren(row);
    };
    const sync = () => {
        node('route-create').hidden = !can('POST');
        node('route-create').disabled = busy || !can('POST');
        node('route-dialog-controls').disabled = busy;
        form.querySelectorAll('input,textarea,select').forEach(
            (input) =>
                (input.disabled = busy || readOnly || Boolean(selected && ['code', 'carrierId'].includes(input.name))),
        );
        for (const select of form.querySelectorAll('[data-dependent-parent]')) {
            select.disabled =
                busy ||
                readOnly ||
                !select.closest('.route-stop-row').querySelector(`[name="${select.dataset.dependentParent}"]`).value;
        }
        node('route-save').hidden = readOnly;
        node('route-add-stop').hidden = readOnly;
        if (node('route-add-stop-top')) node('route-add-stop-top').hidden = readOnly;
    };
    const perform = async (action, { page = true } = {}) => {
        if (busy) return;
        busy = true;
        if (page) {
            root.setAttribute('aria-busy', 'true');
            node('route-controls').disabled = true;
            node('route-status').textContent = labels.loading;
        }
        node('route-conflict').hidden = true;
        sync();
        feedback('', false, modal.isOpen ? 'route-form-feedback' : 'route-feedback');
        try {
            await action();
        } catch (error) {
            if ([401, 403].includes(error.response?.status)) empty(labels.noRead);
            failure(error, modal.isOpen ? 'route-form-feedback' : 'route-feedback');
            node('route-conflict').hidden = error.response?.status !== 409;
        } finally {
            busy = false;
            if (page) {
                root.setAttribute('aria-busy', 'false');
                node('route-controls').disabled = false;
                node('route-status').textContent = '';
            }
            sync();
            if (modal.isOpen && !node('route-dialog').contains(document.activeElement))
                node('route-dialog-title').focus();
        }
    };
    const refresh = async () => {
        capability = await window.VietRouteAccess.load('ROUTE');
        sync();
    };
    const load = async (query = pager.query) => {
        if (!can('GET')) {
            empty(labels.noRead);
            return;
        }
        const params = {
            query: search.elements.query.value.trim(),
            ...(search.elements.active.value ? { active: search.elements.active.value } : {}),
        };
        const page = await tables.readPage(
            async (paging) => (await api.get(path, { params: { ...params, ...paging }, timeout: 10000 })).data.data,
            query,
        );
        node('route-body').replaceChildren();
        for (const item of page.content) {
            const row = text('tr', '');
            for (const value of [item.code, english ? item.nameEn : item.nameVi, item.carrierName, item.stopCount])
                row.append(text('td', value));
            row.append(
                (tables.statusCell || ((label) => text('td', label)))(
                    item.active ? labels.active : labels.inactive,
                    item.active ? 'OPEN' : 'CANCELLED',
                ),
            );
            const cell = text('td', '');
            cell.className = 'table-actions';
            const actions = text('div', '');
            actions.className = 'row-actions';
            if (can('GET', '/{id}'))
                actions.append(
                    tables.actionButton(`${labels.view}: ${item.code}`, 'view', (trigger) =>
                        perform(() => open(item, true, trigger), { page: false }),
                    ),
                );
            if (item.canUpdate && can('GET', '/{id}') && can('PUT', '/{id}'))
                actions.append(
                    tables.actionButton(`${labels.edit}: ${item.code}`, 'edit', (trigger) =>
                        perform(() => open(item, false, trigger), { page: false }),
                    ),
                );
            cell.append(actions);
            row.append(cell);
            node('route-body').append(row);
        }
        if (!page.content.length) empty(labels.empty);
        pager.update(page);
    };
    const choices = (url, params = {}) =>
        tables.readOptions(
            async (paging) => (await api.get(url, { params: { ...params, ...paging }, timeout: 10000 })).data.data,
        );
    const findProvinces = async () => {
        provinces = await choices('/api/v1/categories', { refType: 'PROVINCE' });
    };
    const findLocations = async (row) => {
        const province = row.querySelector('[name="stopWardId"]'),
            select = row.querySelector('[name="locationId"]');
        select.replaceChildren(option('', labels.choose));
        if (!province.value) return;
        const items = await choices('/api/v1/categories', { refType: 'LOCATION', parentId: province.value });
        for (const item of items) locations.set(item.id, item);
        select.replaceChildren(option('', labels.choose), ...items.map((item) => option(item.id, placeLabel(item))));
    };
    const findCarriers = async () => {
        const items = await choices(`${path}/carriers`);
        const select = form.elements.carrierId,
            current = select.selectedOptions[0];
        const options = items.map((item) => option(item.id, `${item.code} · ${item.name}`));
        if (current?.value && !items.some((item) => String(item.id) === current.value))
            options.unshift(option(current.value, current.textContent));
        select.replaceChildren(option('', labels.choose), ...options);
        if (current?.value) select.value = current.value;
    };
    const stopTabLabel = node('route-stops-tab')?.textContent || '';
    const renumber = ({ cascade = false } = {}) => {
        const rows = Array.from(node('route-stop-list').children);
        let previousDeparture = -1;
        let previousFare = 0;
        let readyCount = 0;
        rows.forEach((row, index) => {
            row.querySelector('h3').textContent = `${labels.stop} ${index + 1}`;
            row.setAttribute('role', 'group');
            row.setAttribute('aria-label', `${labels.stop} ${index + 1}`);
            const arrival = row.querySelector('[name="arrivalOffsetMinutes"]');
            const departure = row.querySelector('[name="departureOffsetMinutes"]');
            const fare = row.querySelector('[name="cumulativeFare"]');
            const location = row.querySelector('[name="locationId"]');
            if (location?.value) readyCount++;
            if (index === 0) {
                if (arrival) {
                    arrival.min = '0';
                    arrival.max = '0';
                    arrival.readOnly = true;
                    if (cascade) arrival.value = '0';
                }
                if (fare) {
                    fare.min = '0';
                    fare.max = '0';
                    fare.readOnly = true;
                    if (cascade) fare.value = '0';
                }
                if (departure) {
                    departure.min = '0';
                    if (cascade && Number(departure.value) < 0) departure.value = '0';
                }
            } else {
                const minArrival = previousDeparture + 1;
                if (arrival) {
                    arrival.readOnly = false;
                    arrival.max = '43200';
                    arrival.min = String(minArrival);
                    if (cascade && Number(arrival.value) < minArrival) arrival.value = String(minArrival);
                }
                const currentArrival = Number(arrival?.value || 0);
                const minDeparture = Math.max(minArrival, currentArrival);
                if (departure) {
                    departure.min = String(minDeparture);
                    if (cascade && Number(departure.value) < minDeparture) departure.value = String(minDeparture);
                }
                if (fare) {
                    fare.readOnly = false;
                    fare.max = '9999999999.99';
                    fare.min = String(previousFare);
                    if (cascade && Number(fare.value) < previousFare) fare.value = String(previousFare);
                }
            }
            const up = row.querySelector('[data-stop-action="up"]');
            const down = row.querySelector('[data-stop-action="down"]');
            const remove = row.querySelector('[data-stop-action="remove"]');
            if (up) up.disabled = busy || readOnly || index === 0;
            if (down) down.disabled = busy || readOnly || index === rows.length - 1;
            if (remove) remove.disabled = busy || readOnly || rows.length <= 2;
            previousDeparture = Number(departure?.value || 0);
            previousFare = Number(fare?.value || 0);
        });
        if (node('route-stops-tab'))
            node('route-stops-tab').textContent = `${stopTabLabel} (${readyCount}/${rows.length})`;
        if (node('route-stops-summary'))
            node('route-stops-summary').textContent = english
                ? `Locations selected: ${readyCount}/${rows.length} stops`
                : `Đã chọn địa điểm: ${readyCount}/${rows.length} điểm`;
    };
    const addStop = (item = {}) => {
        const previousRow = node('route-stop-list').lastElementChild;
        const previousDeparture = previousRow
            ? Number(previousRow.querySelector('[name="departureOffsetMinutes"]')?.value || 0)
            : 0;
        const defaultOffset = previousRow ? previousDeparture + 30 : 0;
        const row = text('section', '');
        row.className = 'route-stop-row';
        row.append(text('h3', ''));
        const grid = text('div', '');
        grid.className = 'dialog-form-grid';
        const field = (name, label, type, value) => {
            const wrap = text('label', '');
            wrap.append(text('span', label));
            const input = document.createElement(type === 'select' ? 'select' : 'input');
            input.name = name;
            input.className = type === 'select' ? 'form-select' : 'form-control';
            if (type !== 'select') input.type = type;
            input.required = true;
            if (type === 'number') {
                input.min = '0';
                input.max = name === 'cumulativeFare' ? '9999999999.99' : '43200';
                input.step = name === 'cumulativeFare' ? '0.01' : '1';
            }
            if (type === 'select')
                input.replaceChildren(
                    option('', labels.choose),
                    ...Array.from(locations.values()).map((place) => option(place.id, placeLabel(place))),
                );
            input.value = String(value ?? '');
            wrap.append(input);
            grid.append(wrap);
        };
        const provinceLabel = text('label', ''),
            province = document.createElement('select');
        provinceLabel.append(text('span', labels.province));
        province.name = 'stopProvinceId';
        province.className = 'form-select';
        province.replaceChildren(option('', labels.choose), ...provinces.map((value) => option(value.id, value.name)));
        provinceLabel.append(province);
        grid.append(provinceLabel);
        field('locationId', labels.location, 'select', item.locationId);
        const location = row.querySelector('[name="locationId"]') || grid.querySelector('[name="locationId"]');
        location.replaceChildren(option('', labels.choose));
        if (item.locationId) location.append(option(item.locationId, placeLabel(item)));
        location.value = String(item.locationId ?? '');
        const wardLabel = text('label', ''),
            ward = document.createElement('select');
        wardLabel.append(text('span', labels.ward));
        ward.name = 'stopWardId';
        ward.className = 'form-select';
        ward.dataset.dependentParent = 'stopProvinceId';
        ward.replaceChildren(option('', labels.choose));
        if (item.wardId) ward.append(option(item.wardId, item.wardName));
        ward.value = String(item.wardId ?? '');
        if (item.provinceId) {
            if (!provinces.some((value) => value.id === item.provinceId)) {
                province.append(option(item.provinceId, item.provinceName));
            }
            province.value = String(item.provinceId);
        }
        wardLabel.append(ward);
        provinceLabel.after(wardLabel);
        location.dataset.dependentParent = 'stopWardId';
        province.addEventListener('change', () =>
            perform(
                async () => {
                    ward.replaceChildren(option('', labels.choose));
                    location.replaceChildren(option('', labels.choose));
                    renumber();
                    if (!province.value) return;
                    const items = await choices('/api/v1/categories', { refType: 'WARD', parentId: province.value });
                    ward.replaceChildren(
                        option('', labels.choose),
                        ...items.map((value) => option(value.id, value.name)),
                    );
                },
                { page: false },
            ),
        );
        ward.addEventListener('change', () =>
            perform(
                async () => {
                    await findLocations(row);
                    renumber();
                },
                { page: false },
            ),
        );
        location.addEventListener('change', () => renumber());
        field('arrivalOffsetMinutes', labels.arrival, 'number', item.arrivalOffsetMinutes ?? defaultOffset);
        field('departureOffsetMinutes', labels.departure, 'number', item.departureOffsetMinutes ?? defaultOffset);
        field('cumulativeFare', labels.fare, 'number', item.cumulativeFare ?? 0);
        for (const name of ['arrivalOffsetMinutes', 'departureOffsetMinutes', 'cumulativeFare']) {
            const input = grid.querySelector(`[name="${name}"]`);
            input?.addEventListener('change', () => renumber({ cascade: true }));
            input?.addEventListener('input', () => renumber({ cascade: false }));
        }
        for (const [name, label] of [
            ['pickupAllowed', labels.pickup],
            ['dropoffAllowed', labels.dropoff],
        ]) {
            const wrap = text('label', '');
            wrap.className = 'check-label';
            const input = document.createElement('input');
            input.type = 'checkbox';
            input.name = name;
            input.checked = item[name] ?? true;
            wrap.append(input, text('span', label));
            grid.append(wrap);
        }
        row.append(grid);
        const actions = text('div', '');
        actions.className = 'toolbar-actions';
        for (const [action, label] of [
            ['up', labels.up],
            ['down', labels.down],
            ['remove', labels.remove],
        ]) {
            const button = text('button', label);
            button.type = 'button';
            button.className = 'button button-outline';
            button.dataset.stopAction = action;
            button.hidden = readOnly;
            button.addEventListener('click', () => {
                if (busy || readOnly) return;
                if (action === 'up' && row.previousElementSibling) row.previousElementSibling.before(row);
                if (action === 'down' && row.nextElementSibling) row.nextElementSibling.after(row);
                if (action === 'remove') row.remove();
                renumber({ cascade: true });
            });
            actions.append(button);
        }
        row.append(actions);
        node('route-stop-list').append(row);
        renumber();
    };
    const open = async (item, view, trigger) => {
        readOnly = view;
        selected = item ? (await api.get(`${path}/${item.id}`, { timeout: 10000 })).data.data : null;
        form.reset();
        locations.clear();
        node('route-stop-list').replaceChildren();
        if (selected) {
            form.elements.carrierId.replaceChildren(option(selected.carrierId, selected.carrierName));
            for (const key of ['code', 'nameVi', 'nameEn', 'description']) form.elements[key].value = selected[key];
            form.elements.active.checked = selected.active;
            for (const stop of selected.stops)
                locations.set(stop.locationId, { id: stop.locationId, nameVi: stop.nameVi, nameEn: stop.nameEn });
            if (!view) await findProvinces();
            for (const stop of selected.stops) addStop(stop);
        } else {
            await findCarriers();
            await findProvinces();
            addStop();
            addStop();
        }
        feedback('', false, 'route-form-feedback');
        node('route-conflict').hidden = true;
        sync();
        modal.open(trigger);
        requestAnimationFrame(() => {
            tabs.select('route-info');
            sync();
            if (readOnly) node('route-dialog-title').focus();
            else form.elements.nameVi.focus();
        });
    };
    const validateStops = (rows) => {
        const showStopError = (message, focusTarget) => {
            tabs.select('route-stops');
            feedback(message, false, 'route-form-feedback');
            requestAnimationFrame(() => focusTarget?.focus());
            return false;
        };
        if (rows.length < 2 || rows.length > 32) {
            return showStopError(
                english ? 'Route must have between 2 and 32 stops.' : 'Tuyến phải có từ 2 đến 32 điểm dừng.',
                node('route-add-stop'),
            );
        }
        const seenLocations = new Set();
        let previousDeparture = -1;
        let previousFare = 0;
        for (let i = 0; i < rows.length; i++) {
            const row = rows[i];
            const get = (name) => row.querySelector(`[name="${name}"]`);
            const stopLabel = `${labels.stop} ${i + 1}`;
            const locationId = Number(get('locationId').value);
            if (!locationId) {
                const target = !get('stopProvinceId').value
                    ? get('stopProvinceId')
                    : !get('stopWardId').value
                      ? get('stopWardId')
                      : get('locationId');
                return showStopError(
                    english ? `${stopLabel}: please choose a location.` : `${stopLabel}: vui lòng chọn địa điểm.`,
                    target,
                );
            }
            if (seenLocations.has(locationId)) {
                return showStopError(
                    english
                        ? `${stopLabel}: location cannot be duplicated.`
                        : `${stopLabel}: không được trùng địa điểm với điểm khác.`,
                    get('locationId'),
                );
            }
            seenLocations.add(locationId);
            const arrival = Number(get('arrivalOffsetMinutes').value);
            const departure = Number(get('departureOffsetMinutes').value);
            const fare = Number(get('cumulativeFare').value);
            if (i === 0 && arrival !== 0) {
                return showStopError(
                    english
                        ? `${stopLabel}: first stop arrival offset must be 0.`
                        : `${stopLabel}: phút đến của điểm đầu tiên phải bằng 0.`,
                    get('arrivalOffsetMinutes'),
                );
            }
            if (i === 0 && fare !== 0) {
                return showStopError(
                    english
                        ? `${stopLabel}: first stop cumulative fare must be 0.`
                        : `${stopLabel}: giá cộng dồn của điểm đầu tiên phải bằng 0.`,
                    get('cumulativeFare'),
                );
            }
            if (i === 0 && !get('pickupAllowed').checked) {
                return showStopError(
                    english
                        ? `${stopLabel}: first stop must allow pickup.`
                        : `${stopLabel}: điểm đầu tiên phải cho phép đón khách.`,
                    get('pickupAllowed'),
                );
            }
            if (i === rows.length - 1 && !get('dropoffAllowed').checked) {
                return showStopError(
                    english
                        ? `${stopLabel}: last stop must allow dropoff.`
                        : `${stopLabel}: điểm cuối cùng phải cho phép trả khách.`,
                    get('dropoffAllowed'),
                );
            }
            if (arrival <= previousDeparture) {
                return showStopError(
                    english
                        ? `${stopLabel}: arrival minutes must be greater than previous stop departure (${previousDeparture}).`
                        : `${stopLabel}: phút đến phải lớn hơn phút đi của điểm trước (${previousDeparture}).`,
                    get('arrivalOffsetMinutes'),
                );
            }
            if (departure < arrival) {
                return showStopError(
                    english
                        ? `${stopLabel}: departure minutes must be at least arrival minutes.`
                        : `${stopLabel}: phút đi phải lớn hơn hoặc bằng phút đến.`,
                    get('departureOffsetMinutes'),
                );
            }
            if (fare < previousFare) {
                return showStopError(
                    english
                        ? `${stopLabel}: cumulative fare must not decrease.`
                        : `${stopLabel}: giá cộng dồn không được nhỏ hơn điểm trước.`,
                    get('cumulativeFare'),
                );
            }
            previousDeparture = departure;
            previousFare = fare;
        }
        return true;
    };
    form.addEventListener('submit', (event) => {
        event.preventDefault();
        if (busy || readOnly) return;
        const invalid = form.querySelector(':invalid');
        if (invalid) {
            const panel = invalid.closest('[role="tabpanel"]');
            if (panel) tabs.select(panel.id);
        }
        if (!window.VietRouteForms.validate(form)) {
            const firstInvalid = form.querySelector('.is-invalid');
            const panel = firstInvalid?.closest('[role="tabpanel"]');
            if (panel) tabs.select(panel.id);
            return;
        }
        const rows = Array.from(node('route-stop-list').children);
        if (!validateStops(rows)) return;
        void perform(
            async () => {
                const data = form.elements;
                const stops = rows.map((row) => {
                    const get = (name) => row.querySelector(`[name="${name}"]`);
                    return {
                        locationId: Number(get('locationId').value),
                        arrivalOffsetMinutes: Number(get('arrivalOffsetMinutes').value),
                        departureOffsetMinutes: Number(get('departureOffsetMinutes').value),
                        cumulativeFare: get('cumulativeFare').value,
                        pickupAllowed: get('pickupAllowed').checked,
                        dropoffAllowed: get('dropoffAllowed').checked,
                    };
                });
                const body = {
                    carrierId: Number(data.carrierId.value),
                    code: data.code.value.trim(),
                    nameVi: data.nameVi.value.trim(),
                    nameEn: data.nameEn.value.trim(),
                    description: data.description.value.trim(),
                    active: data.active.checked,
                    stops,
                    ...(selected ? { version: selected.version } : {}),
                };
                const result = await mutate(
                    `${path}${selected ? `/${selected.id}` : ''}`,
                    body,
                    selected ? 'put' : 'post',
                );
                node('route-dialog').close();
                selected = null;
                feedback(result.data.message, true, 'route-feedback');
                await load({ ...pager.query, page: 0 });
            },
            { page: false },
        );
    });
    node('route-create').addEventListener('click', (event) =>
        perform(() => open(null, false, event.currentTarget), { page: false }),
    );
    node('route-refresh').addEventListener('click', () =>
        perform(async () => {
            await refresh();
            await load();
        }),
    );
    search.addEventListener('submit', (event) => {
        event.preventDefault();
        if (window.VietRouteForms.validate(search)) void perform(() => load({ ...pager.query, page: 0 }));
    });
    const appendNewStop = () => {
        if (!busy && !readOnly && node('route-stop-list').children.length < 32) {
            addStop();
            sync();
        }
    };
    node('route-add-stop').addEventListener('click', appendNewStop);
    node('route-add-stop-top')?.addEventListener('click', appendNewStop);
    void perform(async () => {
        await refresh();
        await load();
    });
})();
