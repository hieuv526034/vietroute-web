/* Điều hành chuyến: capability/scoped flags chỉ hiển thị; backend kiểm lại lịch, version và capacity. */
(() => {
    'use strict';
    const root = document.getElementById('trip-workspace');
    if (!root) return;
    const node = (id) => document.getElementById(id),
        labels = root.dataset,
        { api, mutate, feedback, failure } = window.VietRoute,
        tables = window.VietRouteTable;
    const path = '/api/v1/admin/trips',
        form = node('trip-form'),
        search = node('trip-search'),
        english = document.documentElement.lang.startsWith('en');
    let busy = false,
        selected = null,
        readOnly = false,
        capability = { targets: [] },
        tripMap = null,
        tripLayer = null,
        tripBounds = null;
    const vehicleCapacities = new Map();
    const modal = window.VietRouteUI.modal('trip-dialog', { busy: () => busy }),
        tabs = window.VietRouteUI.tabs(node('trip-tabs'));
    const pager = tables.pager('trip', { busy: () => busy, onChange: (query) => perform(() => load(query)) });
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
    const state = (value) =>
        labels[value.toLowerCase().replace(/_([a-z])/g, (_, letter) => letter.toUpperCase())] || value;
    const date = (value) =>
        value
            ? new Intl.DateTimeFormat(english ? 'en-GB' : 'vi-VN', {
                  dateStyle: 'short',
                  timeStyle: 'short',
                  timeZone: 'Asia/Ho_Chi_Minh',
              }).format(new Date(value))
            : '—';
    const inputDate = (value) => new Date(new Date(value).getTime() + 7 * 60 * 60 * 1000).toISOString().slice(0, 16);
    const pickers = Array.from(form.querySelectorAll('.trip-picker')).map((element) => ({
        element,
        select: form.elements[element.dataset.field],
        kind: element.dataset.kind,
        ready: false,
    }));
    const empty = (message) => {
        const row = text('tr', ''),
            cell = text('td', message);
        cell.colSpan = 8;
        row.append(cell);
        node('trip-body').replaceChildren(row);
    };
    const editable = () => !readOnly && (!selected || ['DRAFT', 'OPEN'].includes(selected.status));
    const noticeAllowed = () =>
        !readOnly && selected && ['OPEN', 'IN_PROGRESS'].includes(selected.status) && can('PUT', '/{id}/notice');
    const sync = () => {
        node('trip-create').hidden = !can('POST');
        node('trip-create').disabled = busy || !can('POST');
        node('trip-dialog-controls').disabled = busy;
        form.querySelectorAll('input,select,textarea').forEach((input) => {
            input.disabled =
                busy ||
                !editable() ||
                Boolean(selected && ['code', 'carrierId', 'routeId'].includes(input.name)) ||
                Boolean(selected?.status === 'OPEN' && input.name === 'departureAt');
        });
        for (const picker of pickers) {
            const fixed = Boolean(selected && ['CARRIER', 'ROUTE'].includes(picker.kind));
            picker.select.disabled =
                busy ||
                fixed ||
                !editable() ||
                !picker.ready ||
                (picker.kind !== 'CARRIER' && !form.elements.carrierId.value);
        }
        node('trip-schedule').hidden =
            readOnly ||
            !selected ||
            selected.serviceSourceId != null ||
            !can('PUT', '/{id}/schedule') ||
            (!selected.dailyService && ['DRAFT', 'CANCELLED'].includes(selected.status));
        node('trip-schedule').disabled = busy;
        node('trip-schedule').textContent = selected?.dailyService ? labels.dailyStop : labels.dailyStart;
        node('trip-save').hidden = !editable() || Boolean(selected?.dailyService);
        node('trip-save').disabled =
            busy ||
            pickers.some((picker) => !picker.ready && !(selected && ['CARRIER', 'ROUTE'].includes(picker.kind)));
        form.elements.note.disabled = busy || (!editable() && !noticeAllowed());
        node('trip-notice').hidden = !noticeAllowed();
        node('trip-open').hidden = !editable() || selected?.status !== 'DRAFT' || !can('PUT', '/{id}/state');
        node('trip-cancel').hidden = !editable() || !selected || !can('PUT', '/{id}/state');
    };
    const perform = async (action, { page = true } = {}) => {
        if (busy) return;
        busy = true;
        if (page) {
            root.setAttribute('aria-busy', 'true');
            node('trip-controls').disabled = true;
            node('trip-status').textContent = labels.loading;
        }
        node('trip-conflict').hidden = true;
        sync();
        feedback('', false, modal.isOpen ? 'trip-form-feedback' : 'trip-feedback');
        try {
            await action();
        } catch (error) {
            if ([401, 403].includes(error.response?.status)) empty(labels.noRead);
            failure(error, modal.isOpen ? 'trip-form-feedback' : 'trip-feedback');
            node('trip-conflict').hidden = error.response?.status !== 409;
        } finally {
            busy = false;
            if (page) {
                root.setAttribute('aria-busy', 'false');
                node('trip-controls').disabled = false;
                node('trip-status').textContent = '';
            }
            sync();
            if (modal.isOpen && !node('trip-dialog').contains(document.activeElement))
                node('trip-dialog-title').focus();
        }
    };
    const refresh = async () => {
        capability = await window.VietRouteAccess.load('TRIP');
        sync();
    };
    const load = async (query = pager.query) => {
        if (!can('GET')) {
            empty(labels.noRead);
            return;
        }
        const params = {
            query: search.elements.query.value.trim(),
            ...(search.elements.status.value ? { status: search.elements.status.value } : {}),
            ...(search.elements.date.value ? { date: search.elements.date.value } : {}),
        };
        const page = await tables.readPage(
            async (paging) => (await api.get(path, { params: { ...params, ...paging }, timeout: 10000 })).data.data,
            query,
        );
        node('trip-body').replaceChildren();
        for (const item of page.content) {
            const row = text('tr', '');
            for (const value of [
                item.code,
                english ? item.nameEn : item.nameVi,
                item.carrierName,
                date(item.departureAt) + (item.dailyService ? ' · ' + labels.daily : ''),
                item.plateNumber,
                item.capacity,
            ])
                row.append(text('td', value));
            row.append((tables.statusCell || ((label) => text('td', label)))(state(item.status), item.status));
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
            if (item.canUpdate && can('GET', '/{id}') && can('PUT', '/{id}/assignment'))
                actions.append(
                    tables.actionButton(`${labels.edit}: ${item.code}`, 'edit', (trigger) =>
                        perform(() => open(item, false, trigger), { page: false }),
                    ),
                );
            cell.append(actions);
            row.append(cell);
            node('trip-body').append(row);
        }
        if (!page.content.length) empty(labels.empty);
        pager.update(page);
    };
    const findChoices = async (picker) => {
        const carrierId = form.elements.carrierId.value;
        if (picker.kind !== 'CARRIER' && !carrierId) return;
        const items = await tables.readOptions(
            async (paging) =>
                (
                    await api.get(`${path}/choices`, {
                        params: {
                            kind: picker.kind,
                            ...(carrierId ? { carrierId } : {}),
                            tripId: selected?.id || 0,
                            ...paging,
                        },
                        timeout: 10000,
                    })
                ).data.data,
        );
        const current = picker.select.selectedOptions[0];
        if (picker.kind === 'VEHICLE') {
            for (const item of items) {
                if (item.capacity) vehicleCapacities.set(Number(item.id), Number(item.capacity));
            }
            const maxSeats = vehicleCapacities.get(Number(picker.select.value || current?.value));
            form.elements.capacity.max = String(maxSeats || 200);
        }
        const options = items.map((item) =>
            option(item.id, `${item.code} · ${item.name}${item.capacity ? ` (${item.capacity})` : ''}`),
        );
        if (current?.value && !items.some((item) => String(item.id) === current.value))
            options.unshift(option(current.value, current.textContent));
        picker.select.replaceChildren(option('', labels.choose), ...options);
        if (current?.value) picker.select.value = current.value;
        picker.ready = true;
    };
    const renderTripMap = (stops) => {
        const wrap = node('trip-route-map-wrap');
        const canvas = node('trip-route-map');
        if (!wrap || !canvas || !window.L) {
            if (wrap) wrap.hidden = true;
            return;
        }
        const points = (stops || [])
            .map((stop) => ({
                stop,
                lat: Number(stop.latitude),
                lng: Number(stop.longitude),
            }))
            .filter((entry) => Number.isFinite(entry.lat) && Number.isFinite(entry.lng));
        if (!points.length) {
            wrap.hidden = true;
            tripBounds = null;
            return;
        }
        wrap.hidden = false;
        if (!tripMap) {
            tripMap = window.L.map(canvas, { scrollWheelZoom: false });
            window.L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
                maxZoom: 19,
                attribution:
                    '&copy; <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener">OpenStreetMap</a>',
            }).addTo(tripMap);
            tripLayer = window.L.layerGroup().addTo(tripMap);
        }
        tripLayer.clearLayers();
        const coords = points.map((p) => [p.lat, p.lng]);
        if (coords.length > 1) {
            window.L.polyline(coords, {
                color: '#0284c7',
                weight: 4,
                opacity: 0.78,
                dashArray: '7 7',
            }).addTo(tripLayer);
            const doneCoords = points.filter((p) => p.stop.actualArrivalAt).map((p) => [p.lat, p.lng]);
            if (doneCoords.length > 1) {
                window.L.polyline(doneCoords, {
                    color: '#126b55',
                    weight: 5,
                    opacity: 0.95,
                }).addTo(tripLayer);
            }
        }
        for (const { stop, lat, lng } of points) {
            const done = Boolean(stop.actualArrivalAt);
            const icon = window.L.divIcon({
                className: 'journey-map-pin-wrap',
                html: `<span class="journey-map-pin${done ? ' is-done' : ''}">${Number(stop.stopOrder) || ''}</span>`,
                iconSize: [28, 28],
                iconAnchor: [14, 14],
            });
            const popup = document.createElement('div');
            popup.className = 'journey-map-popup';
            popup.append(
                text('strong', `${stop.stopOrder}. ${english ? stop.nameEn : stop.nameVi}`),
                text('div', stop.address || ''),
                text(
                    'small',
                    `${labels.arrival}: ${date(stop.scheduledArrivalAt)} · ${labels.departure}: ${date(stop.scheduledDepartureAt)}`,
                ),
            );
            window.L.marker([lat, lng], { icon }).addTo(tripLayer).bindPopup(popup);
        }
        tripBounds = window.L.latLngBounds(coords);
        if (coords.length === 1) tripMap.setView(coords[0], 13);
        else tripMap.fitBounds(tripBounds, { padding: [28, 28], maxZoom: 13 });
    };
    node('trip-stops-tab')?.addEventListener?.('click', () => {
        requestAnimationFrame(() => {
            if (!tripMap || !tripBounds) return;
            tripMap.invalidateSize();
            if (tripBounds.getNorthEast().equals(tripBounds.getSouthWest())) {
                tripMap.setView(tripBounds.getCenter(), 13);
            } else {
                tripMap.fitBounds(tripBounds, { padding: [28, 28], maxZoom: 13 });
            }
        });
    });
    const detail = () => {
        renderTripMap(selected?.stops);
        node('trip-stop-list').replaceChildren();
        node('trip-event-list').replaceChildren();
        for (const stop of selected?.stops || []) {
            const section = text('section', '');
            section.className = 'route-stop-row';
            section.append(
                text('h3', `${stop.stopOrder}. ${english ? stop.nameEn : stop.nameVi}`),
                text('p', stop.address),
                text(
                    'p',
                    `${labels.arrival}: ${date(stop.scheduledArrivalAt)} · ${labels.departure}: ${date(stop.scheduledDepartureAt)}`,
                ),
                text(
                    'p',
                    `${labels.fare}: ${new Intl.NumberFormat(english ? 'en-GB' : 'vi-VN', { style: 'currency', currency: 'VND' }).format(stop.cumulativeFare)} · ${[stop.pickupAllowed ? labels.pickup : '', stop.dropoffAllowed ? labels.dropoff : ''].filter(Boolean).join(' / ')}`,
                ),
            );
            node('trip-stop-list').append(section);
        }
        for (const event of selected?.events || []) {
            const section = text('section', '');
            section.className = 'route-stop-row';
            section.append(text('h3', `${date(event.createdAt)} · ${state(event.eventType)}`), text('p', event.note));
            node('trip-event-list').append(section);
        }
        if (!selected) {
            node('trip-stop-list').append(text('p', labels.empty));
            node('trip-event-list').append(text('p', labels.empty));
        }
    };
    const open = async (item, view, trigger) => {
        selected = item ? (await api.get(`${path}/${item.id}`, { timeout: 10000 })).data.data : null;
        readOnly = view;
        window.VietRouteForms.clear(form);
        form.reset();
        for (const picker of pickers) {
            picker.ready = false;
            picker.select.replaceChildren(option('', labels.choose));
        }
        if (selected) {
            for (const [key, label] of [
                ['carrierId', selected.carrierName],
                ['routeId', english ? selected.nameEn : selected.nameVi],
                ['vehicleId', selected.plateNumber],
                ['driverId', selected.driverName],
            ])
                form.elements[key].replaceChildren(option(selected[key], label));
            form.elements.code.value = selected.code;
            form.elements.departureAt.value = inputDate(selected.departureAt);
            form.elements.capacity.value = selected.capacity;
            form.elements.note.value = '';
            node('trip-current-state').textContent = `${state(selected.status)} · ${selected.operationNote}`;
            if (!view) await window.VietRouteRequests.allReads(pickers.slice(2).map(findChoices));
        } else {
            node('trip-current-state').textContent = state('DRAFT');
            await findChoices(pickers[0]);
            form.elements.capacity.max = '200';
            form.elements.capacity.value = 1;
        }
        detail();
        feedback('', false, 'trip-form-feedback');
        sync();
        modal.open(trigger);

        requestAnimationFrame(() => {
            tabs.select('trip-info');
            sync();
            node('trip-dialog-title').focus();
        });
    };
    const saved = async (result) => {
        node('trip-dialog').close();
        selected = null;
        feedback(result.data.message, true, 'trip-feedback');
        await load({ ...pager.query, page: 0 });
    };
    form.addEventListener('submit', (event) => {
        event.preventDefault();
        if (busy || !editable() || selected?.dailyService) return;
        tabs.select('trip-info');
        if (!window.VietRouteForms.validate(form)) return;
        const data = form.elements,
            departureAt =
                !selected || selected.status === 'DRAFT'
                    ? new Date(`${data.departureAt.value}:00+07:00`).toISOString()
                    : null;
        if (departureAt && new Date(departureAt).getTime() <= Date.now()) {
            feedback(
                english ? 'Departure time must be in the future.' : 'Thời gian khởi hành phải ở thời điểm tương lai.',
                false,
                'trip-form-feedback',
            );
            data.departureAt.focus();
            return;
        }
        const maxSeats = vehicleCapacities.get(Number(data.vehicleId.value));
        if (maxSeats && Number(data.capacity.value) > maxSeats) {
            feedback(
                english
                    ? `Seats (${data.capacity.value}) cannot exceed vehicle capacity (${maxSeats}).`
                    : `Số ghế mở bán (${data.capacity.value}) không được vượt quá số ghế của xe (${maxSeats}).`,
                false,
                'trip-form-feedback',
            );
            data.capacity.focus();
            return;
        }
        void perform(
            async () => {
                const body = {
                    vehicleId: Number(data.vehicleId.value),
                    driverId: Number(data.driverId.value),
                    capacity: Number(data.capacity.value),
                    ...(selected
                        ? {
                              version: selected.version,
                              note: data.note.value.trim(),
                              departureAt,
                          }
                        : { code: data.code.value.trim(), routeId: Number(data.routeId.value), departureAt }),
                };
                await saved(
                    await mutate(
                        `${path}${selected ? `/${selected.id}/assignment` : ''}`,
                        body,
                        selected ? 'put' : 'post',
                    ),
                );
            },
            { page: false },
        );
    });
    const transition = (status) => {
        if (busy || !editable() || !selected) return;
        tabs.select('trip-info');
        if (status === 'CANCELLED' && !form.elements.note.value.trim()) {
            feedback(labels.noteRequired, false, 'trip-form-feedback');
            form.elements.note.focus();
            return;
        }
        void perform(async () =>
            saved(
                await mutate(
                    `${path}/${selected.id}/state`,
                    { status, version: selected.version, note: form.elements.note.value.trim() },
                    'put',
                ),
            ),
        );
    };
    node('trip-schedule').addEventListener('click', () => {
        if (busy || !selected || !can('PUT', '/{id}/schedule')) return;
        void perform(async () =>
            saved(
                await mutate(
                    `${path}/${selected.id}/schedule`,
                    { version: selected.version, dailyService: !selected.dailyService },
                    'put',
                ),
            ),
        );
    });
    node('trip-open').addEventListener('click', () => transition('OPEN'));
    node('trip-cancel').addEventListener('click', () => transition('CANCELLED'));
    node('trip-notice').addEventListener('click', () => {
        if (busy || !noticeAllowed()) return;
        tabs.select('trip-info');
        if (!form.elements.note.value.trim()) {
            feedback(labels.noteRequired, false, 'trip-form-feedback');
            form.elements.note.focus();
            return;
        }
        void perform(async () =>
            saved(
                await mutate(
                    `${path}/${selected.id}/notice`,
                    { note: form.elements.note.value.trim(), version: selected.version },
                    'put',
                ),
            ),
        );
    });
    form.elements.vehicleId.addEventListener('change', () => {
        const maxSeats = vehicleCapacities.get(Number(form.elements.vehicleId.value));
        form.elements.capacity.max = String(maxSeats || 200);
        if (!maxSeats) return;
        if (!selected || Number(form.elements.capacity.value) > maxSeats) {
            form.elements.capacity.value = String(maxSeats);
        }
        window.VietRouteForms.clear(form.elements.capacity.closest('label'));
    });
    form.elements.carrierId.addEventListener('change', () =>
        perform(
            async () => {
                // Xóa mọi lựa chọn con trước khi gọi API; lỗi không để dùng xe/tài xế của nhà xe cũ.
                for (const picker of pickers.slice(1)) {
                    picker.select.replaceChildren(option('', labels.choose));
                    picker.ready = false;
                }
                await window.VietRouteRequests.allReads(pickers.slice(1).map(findChoices));
            },
            { page: false },
        ),
    );
    node('trip-create').addEventListener('click', (event) =>
        perform(() => open(null, false, event.currentTarget), { page: false }),
    );
    node('trip-refresh').addEventListener('click', () =>
        perform(async () => {
            await refresh();
            await load();
        }),
    );
    search.addEventListener('submit', (event) => {
        event.preventDefault();
        if (window.VietRouteForms.validate(search)) void perform(() => load({ ...pager.query, page: 0 }));
    });
    void perform(async () => {
        await refresh();
        await load();
    });
})();
