/* Tra cứu công khai theo cặp điểm/ngày đón; giá và chỗ do server, giữ lịch dự kiến và mốc tài xế xác nhận riêng biệt. */
(() => {
    'use strict';
    const root = document.getElementById('journey-workspace');
    if (!root) return;
    const node = (id) => document.getElementById(id),
        { api, feedback, failure } = window.VietRoute,
        tables = window.VietRouteTable,
        labels = root.dataset,
        form = node('journey-form'),
        english = document.documentElement.lang.startsWith('en'),
        base = document.querySelector('meta[name="app-base"]').content;
    let busy = false,
        selected = null,
        selectedMatch = null,
        availableMatch = false,
        criteria = { seats: 1 },
        mayBook = false,
        routeMap = null,
        routeLayer = null,
        routeBounds = null;
    const modal = window.VietRouteUI.modal('journey-dialog', { busy: () => busy }),
        tabs = window.VietRouteUI.tabs(node('journey-tabs')),
        pager = tables.pager('journey', { busy: () => busy, onChange: (query) => perform(() => load(query)) }),
        filterToggle = node('journey-filter-toggle'),
        filterPanel = node('journey-filters-panel');
    const setFilterOpen = (open) => {
        const expanded = Boolean(open);
        if (filterPanel) filterPanel.open = expanded;
        if (filterToggle) filterToggle.setAttribute('aria-expanded', String(expanded));
    };
    filterToggle?.addEventListener?.('click', () => setFilterOpen(!filterPanel?.open));
    const pickers = Array.from(form.querySelectorAll('.journey-picker')).map((element) => ({
        side: element.dataset.side,
        province: element.querySelector('[data-place-province]'),
        ward: element.querySelector('[data-place-ward]'),
        select: element.querySelector('[data-place-select]'),
        wardsReady: false,
        ready: false,
    }));
    const filters = Array.from(form.querySelectorAll('.journey-filter-picker')).map((element) => ({
        kind: element.dataset.kind,
        select: element.querySelector('[data-filter-select]'),
    }));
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
            : labels.pending;
    const money = (value) =>
        new Intl.NumberFormat(english ? 'en-GB' : 'vi-VN', { style: 'currency', currency: 'VND' }).format(value);
    const svgIcon = (name) => {
        if (typeof document.createElementNS !== 'function') return text('span', '');
        const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
        svg.setAttribute('class', 'ui-icon');
        svg.setAttribute('viewBox', '0 0 24 24');
        svg.setAttribute('aria-hidden', 'true');
        const use = document.createElementNS('http://www.w3.org/2000/svg', 'use');
        const base = document.querySelector('meta[name="app-base"]')?.content || '';
        use.setAttribute('href', `${base}/assets/icons/ui.svg#${name}`);
        svg.append(use);
        return svg;
    };
    const vehicleIconName = (item) => {
        const label = `${item.vehicleTypeNameVi || ''} ${item.vehicleTypeNameEn || ''}`.toLowerCase();
        if (label.includes('limousine')) return 'limousine';
        if (label.includes('giường') || label.includes('sleeper')) return 'sleeper';
        return 'coach';
    };
    const empty = (message) => {
        const row = text('tr', ''),
            cell = text('td', message);
        cell.colSpan = 8;
        row.append(cell);
        node('journey-body').replaceChildren(row);
        const cards = node('journey-cards');
        if (cards) {
            const box = text('div', message);
            box.className = 'journey-empty-card';
            cards.replaceChildren(box);
        }
    };
    const sync = () => {
        node('journey-dialog-controls').disabled = busy;
        for (const picker of pickers) {
            picker.ward.disabled = busy || !picker.province.value || !picker.wardsReady;
            picker.select.disabled = busy || !picker.ward.value || !picker.ready;
        }
    };
    const perform = async (action, { page = true } = {}) => {
        if (busy) return;
        busy = true;
        if (page) {
            root.setAttribute('aria-busy', 'true');
            node('journey-controls').disabled = true;
            node('journey-status').textContent = labels.loading;
        }
        sync();
        feedback('', false, modal.isOpen ? 'journey-detail-feedback' : 'journey-feedback');
        try {
            await action();
        } catch (error) {
            failure(error, modal.isOpen ? 'journey-detail-feedback' : 'journey-feedback');
        } finally {
            busy = false;
            if (page) {
                root.setAttribute('aria-busy', 'false');
                node('journey-controls').disabled = false;
                node('journey-status').textContent = '';
            }
            sync();
            if (modal.isOpen && !node('journey-dialog').contains(document.activeElement))
                node('journey-dialog-title').focus();
        }
    };
    // API vẫn phân trang ở DB; gom danh mục cho select, không đặt pager cạnh từng trường.
    const choices = (path, params = {}) =>
        tables.readOptions(
            async (paging) => (await api.get(path, { params: { ...params, ...paging }, timeout: 10000 })).data.data,
        );
    const findWards = async (picker) => {
        picker.wardsReady = false;
        picker.ready = false;
        picker.ward.replaceChildren(option('', labels.all));
        picker.select.replaceChildren(option('', labels.all));
        if (!picker.province.value) return;
        const items = await choices('/api/v1/categories', { refType: 'WARD', parentId: picker.province.value });
        picker.ward.replaceChildren(option('', labels.all), ...items.map((item) => option(item.id, item.name)));
        picker.wardsReady = true;
    };
    const findPlaces = async (picker) => {
        picker.ready = false;
        picker.select.replaceChildren(option('', labels.all));
        if (!picker.ward.value) return;
        const items = await choices('/api/v1/categories', { refType: 'LOCATION', parentId: picker.ward.value });
        picker.select.replaceChildren(option('', labels.all), ...items.map((item) => option(item.id, item.name)));
        picker.ready = true;
    };
    const fetchPage = (query = pager.query) =>
        tables.readPage(
            async (paging) =>
                (await api.get('/api/v1/trips', { params: { ...criteria, ...paging }, timeout: 10000 })).data.data,
            query,
        );
    const renderPage = (page) => {
        const cards = node('journey-cards'),
            stagedRows = [],
            stagedCards = [];
        for (const item of page.content) {
            const leg = `${english ? item.pickupNameEn : item.pickupNameVi} → ${english ? item.dropoffNameEn : item.dropoffNameVi}`;
            const row = text('tr', '');
            for (const value of [
                item.code,
                item.carrierName,
                leg,
                date(item.pickupAt),
                date(item.dropoffAt),
                money(item.unitPrice),
                `${item.availableSeats} · ${labels.available}`,
            ])
                row.append(text('td', value));
            const cell = text('td', '');
            cell.className = 'table-actions';
            cell.append(
                tables.actionButton(`${labels.detail}: ${item.code}`, 'view', (trigger) =>
                    perform(() => open(item.tripId, trigger, item), { page: false }),
                ),
            );
            row.append(cell);
            stagedRows.push(row);

            if (cards) {
                const card = document.createElement('article');
                card.className = 'journey-result-card';

                const main = document.createElement('div');
                main.className = 'journey-result-main';

                const iconBox = document.createElement('div');
                const vIcon = vehicleIconName(item);
                iconBox.className = `journey-vehicle-badge is-${vIcon}`;
                iconBox.append(svgIcon(vIcon));

                const info = document.createElement('div');
                info.className = 'journey-result-info';

                const topRow = document.createElement('div');
                topRow.className = 'journey-result-top';
                const timeSpan = text('span', `${date(item.pickupAt)} → ${date(item.dropoffAt)}`);
                timeSpan.className = 'journey-result-time';
                topRow.append(timeSpan);

                const carrierLine = document.createElement('p');
                carrierLine.className = 'journey-result-carrier';
                carrierLine.append(svgIcon('carrier'), text('span', `${item.carrierName} · ${item.code}`));

                const legLine = text('p', leg);
                legLine.className = 'journey-result-leg';

                info.append(topRow, carrierLine, legLine);
                main.append(iconBox, info);

                const footer = document.createElement('div');
                footer.className = 'journey-result-footer';

                const priceWrap = document.createElement('div');
                priceWrap.className = 'journey-result-price-wrap';
                const priceEl = text('div', money(item.unitPrice));
                priceEl.className = 'journey-result-price';
                const seatsEl = text('div', `${item.availableSeats} · ${labels.available}`);
                seatsEl.className = 'journey-result-seats';
                priceWrap.append(priceEl, seatsEl);

                const actionBtn = text('button', labels.detail);
                actionBtn.type = 'button';
                actionBtn.className = 'button';
                actionBtn.addEventListener('click', () =>
                    perform(() => open(item.tripId, actionBtn, item), { page: false }),
                );

                footer.append(priceWrap, actionBtn);
                card.append(main, footer);
                stagedCards.push(card);
            }
        }
        if (!page.content.length) empty(labels.empty);
        else {
            node('journey-body').replaceChildren(...stagedRows);
            if (cards) cards.replaceChildren(...stagedCards);
        }
        pager.update(page);
    };
    const load = async (query = pager.query) => renderPage(await fetchPage(query));
    const fetchFilter = async (filter) => {
        const path = filter.kind === 'CARRIER' ? '/api/v1/carriers' : '/api/v1/categories';
        const items = await choices(path, filter.kind === 'CARRIER' ? {} : { refType: 'VEHICLE_TYPE' });
        return { filter, items };
    };
    const metaCard = (iconName, label, ...children) => {
        const card = document.createElement('div');
        card.className = 'journey-detail-meta-card';
        const iconWrap = document.createElement('span');
        iconWrap.className = 'journey-detail-meta-icon';
        iconWrap.append(svgIcon(iconName));
        const body = document.createElement('div');
        body.className = 'journey-detail-meta-body';
        const labelEl = text('span', label || '');
        labelEl.className = 'journey-detail-meta-label';
        body.append(labelEl, ...children);
        card.append(iconWrap, body);
        return card;
    };
    const detail = () => {
        const item = selected,
            confirmed = item.stops.filter((stop) => stop.actualArrivalAt).at(-1),
            vIcon = vehicleIconName(item);

        const hero = document.createElement('div');
        hero.className = 'journey-detail-hero';
        const badge = document.createElement('div');
        badge.className = `journey-vehicle-badge is-${vIcon}`;
        badge.append(svgIcon(vIcon));
        const heading = document.createElement('div');
        heading.className = 'journey-detail-heading';
        const badgeRow = document.createElement('div');
        badgeRow.className = 'journey-detail-badges';
        const codeChip = text('span', item.code);
        codeChip.className = 'journey-detail-code';
        const statusChip = text('span', state(item.status));
        statusChip.className = 'status-chip';
        statusChip.dataset.status = item.status || '';
        badgeRow.append(codeChip, statusChip);
        const titleEl = text('h3', english ? item.nameEn : item.nameVi);
        titleEl.className = 'journey-detail-title';
        heading.append(badgeRow, titleEl);
        hero.append(badge, heading);

        const metaGrid = document.createElement('div');
        metaGrid.className = 'journey-detail-meta-grid';

        const carrierVal = text('div', item.carrierName);
        carrierVal.className = 'journey-detail-meta-value';
        const phoneLink = document.createElement('a');
        phoneLink.className = 'journey-detail-phone';
        phoneLink.href = `tel:${item.carrierPhone || ''}`;
        phoneLink.append(svgIcon('phone'), text('span', item.carrierPhone || ''));
        const carrierCard = metaCard('carrier', labels.carrier, carrierVal, phoneLink);

        const vehicleVal = text('div', english ? item.vehicleTypeNameEn : item.vehicleTypeNameVi);
        vehicleVal.className = 'journey-detail-meta-value';
        const plateVal = text('span', item.plateNumber);
        plateVal.className = 'journey-detail-plate';
        const vehicleCard = metaCard(vIcon, labels.vehicle, vehicleVal, plateVal);

        const scheduleVal = text('div', `${date(item.departureAt)} → ${date(item.endAt)}`);
        scheduleVal.className = 'journey-detail-meta-value';
        const scheduleCard = metaCard('clock', labels.schedule, scheduleVal);

        const confirmedVal = text(
            'div',
            confirmed
                ? `${english ? confirmed.nameEn : confirmed.nameVi} · ${date(confirmed.actualArrivalAt)}`
                : labels.pending,
        );
        confirmedVal.className = 'journey-detail-meta-value';
        const confirmedCard = metaCard('pin', labels.confirmedStop, confirmedVal);

        metaGrid.append(carrierCard, vehicleCard, scheduleCard, confirmedCard);

        const summaryParts = [hero, metaGrid];
        if (item.operationNote) {
            const noteBox = document.createElement('div');
            noteBox.className = 'journey-detail-note';
            const noteText = text('p', item.operationNote);
            noteBox.append(noteText);
            summaryParts.push(noteBox);
        }
        node('journey-summary').replaceChildren(...summaryParts);

        const stopCards = [];
        for (const stop of item.stops) {
            const section = document.createElement('section');
            section.className = 'journey-stop-card';

            const marker = document.createElement('div');
            marker.className = 'journey-stop-marker';
            const num = text('span', stop.stopOrder);
            num.className = `journey-stop-num${stop.actualArrivalAt ? ' is-done' : ''}`;
            const line = document.createElement('span');
            line.className = 'journey-stop-connector';
            marker.append(num, line);

            const content = document.createElement('div');
            content.className = 'journey-stop-content';

            const head = document.createElement('div');
            head.className = 'journey-stop-head';
            const titleBox = document.createElement('div');
            titleBox.className = 'journey-stop-title-wrap';
            const stopTitle = text('h3', english ? stop.nameEn : stop.nameVi);
            titleBox.append(stopTitle);

            const tags = document.createElement('div');
            tags.className = 'journey-stop-tags';
            if (stop.pickupAllowed) {
                const pick = text('span', labels.pickup);
                pick.className = 'journey-stop-tag is-pickup';
                tags.append(pick);
            }
            if (stop.dropoffAllowed) {
                const drop = text('span', labels.dropoff);
                drop.className = 'journey-stop-tag is-dropoff';
                tags.append(drop);
            }
            if (tags.children.length) titleBox.append(tags);

            const map = document.createElement('a');
            map.href = `https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(`${stop.latitude},${stop.longitude}`)}`;
            map.target = '_blank';
            map.rel = 'noopener noreferrer';
            map.className = 'button button-outline journey-stop-map';
            map.append(svgIcon('map'), text('span', labels.map));

            head.append(titleBox, map);

            const addr = text('p', stop.address);
            addr.className = 'journey-stop-address';

            const times = document.createElement('div');
            times.className = 'journey-stop-times';
            const plannedBox = document.createElement('div');
            plannedBox.className = 'journey-stop-time-pill';
            plannedBox.append(
                text('span', labels.planned),
                text('strong', `${date(stop.scheduledArrivalAt)} → ${date(stop.scheduledDepartureAt)}`),
            );
            const actualBox = document.createElement('div');
            actualBox.className = 'journey-stop-time-pill is-actual';
            actualBox.append(
                text('span', labels.actual),
                text('strong', `${date(stop.actualArrivalAt)} → ${date(stop.actualDepartureAt)}`),
            );
            times.append(plannedBox, actualBox);

            content.append(head, addr, times);
            section.append(marker, content);
            stopCards.push(section);
        }
        node('journey-stop-list').replaceChildren(...stopCards);
        renderRouteMap(item.stops || []);
        const book = node('journey-book');
        book.hidden = (!mayBook && labels.authenticated === 'true') || !availableMatch;
        const availNode = node('journey-availability');
        availNode.textContent = availableMatch ? labels.available : labels.unavailable;
        availNode.dataset.available = String(Boolean(availableMatch));
        book.textContent = labels.authenticated === 'true' ? labels.book : labels.login;
        book.href =
            labels.authenticated === 'true'
                ? `${base}/my-bookings?${new URLSearchParams({ lang: document.documentElement.lang, tripId: item.id, ...(selectedMatch ? { pickupStopId: selectedMatch.pickupStopId, dropoffStopId: selectedMatch.dropoffStopId, seats: criteria?.seats || 1 } : {}) })}`
                : `${base}/login?lang=${document.documentElement.lang}`;
    };
    const renderRouteMap = (stops) => {
        const wrap = node('journey-route-map-wrap');
        const canvas = node('journey-route-map');
        if (!wrap || !canvas || !window.L) {
            if (wrap) wrap.hidden = true;
            return;
        }
        const points = stops
            .map((stop) => ({
                stop,
                lat: Number(stop.latitude),
                lng: Number(stop.longitude),
            }))
            .filter((entry) => Number.isFinite(entry.lat) && Number.isFinite(entry.lng));
        if (!points.length) {
            wrap.hidden = true;
            routeBounds = null;
            return;
        }
        wrap.hidden = false;
        if (!routeMap) {
            routeMap = window.L.map(canvas, { scrollWheelZoom: false });
            window.L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
                maxZoom: 19,
                attribution:
                    '&copy; <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener">OpenStreetMap</a>',
            }).addTo(routeMap);
            routeLayer = window.L.layerGroup().addTo(routeMap);
        }
        routeLayer.clearLayers();
        const coords = points.map((p) => [p.lat, p.lng]);
        if (coords.length > 1) {
            window.L.polyline(coords, {
                color: '#0284c7',
                weight: 4,
                opacity: 0.78,
                dashArray: '7 7',
            }).addTo(routeLayer);
            const doneCoords = points.filter((p) => p.stop.actualArrivalAt).map((p) => [p.lat, p.lng]);
            if (doneCoords.length > 1) {
                window.L.polyline(doneCoords, {
                    color: '#126b55',
                    weight: 5,
                    opacity: 0.95,
                }).addTo(routeLayer);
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
                    `${labels.planned}: ${date(stop.scheduledArrivalAt)} → ${date(stop.scheduledDepartureAt)}`,
                ),
            );
            window.L.marker([lat, lng], { icon }).addTo(routeLayer).bindPopup(popup);
        }
        routeBounds = window.L.latLngBounds(coords);
        if (coords.length === 1) routeMap.setView(coords[0], 13);
        else routeMap.fitBounds(routeBounds, { padding: [28, 28], maxZoom: 13 });
    };
    node('journey-stops-tab')?.addEventListener?.('click', () => {
        requestAnimationFrame(() => {
            if (!routeMap || !routeBounds) return;
            routeMap.invalidateSize();
            if (routeBounds.getNorthEast().equals(routeBounds.getSouthWest())) {
                routeMap.setView(routeBounds.getCenter(), 13);
            } else {
                routeMap.fitBounds(routeBounds, { padding: [28, 28], maxZoom: 13 });
            }
        });
    });
    const findTripMatch = () => {
        const pickup = selected.stops.find((stop) => stop.pickupAllowed && !stop.actualDepartureAt);
        const dropoff =
            pickup && selected.stops.findLast((stop) => stop.dropoffAllowed && stop.stopOrder > pickup.stopOrder);
        return dropoff ? { pickupStopId: pickup.id, dropoffStopId: dropoff.id } : null;
    };
    const checkAvailability = async () => {
        availableMatch = false;
        node('journey-book').hidden = true;
        const match = selectedMatch;
        if (!match) return;
        const quote = (
            await api.get(`/api/v1/trips/${selected.id}/quote`, {
                params: { pickupStopId: match.pickupStopId, dropoffStopId: match.dropoffStopId, seats: criteria.seats },
                timeout: 10000,
            })
        ).data.data;
        availableMatch = quote.accepting;
    };
    const open = async (id, trigger, match = null) => {
        selected = (await api.get(`/api/v1/trips/${id}`, { timeout: 10000 })).data.data;
        selectedMatch = match || findTripMatch();
        await checkAvailability();
        detail();
        modal.open(trigger);
        requestAnimationFrame(() => {
            tabs.select('journey-info');
            node('journey-dialog-title').focus();
        });
    };
    // Đổi một cận phải bỏ lỗi quan hệ cũ ở cận còn lại; server vẫn kiểm lại toàn bộ khoảng giá.
    for (const name of ['minPrice', 'maxPrice'])
        form.elements[name].addEventListener('input', () =>
            window.VietRouteForms.clear(form.elements.maxPrice.closest('label')),
        );
    form.addEventListener('submit', (event) => {
        event.preventDefault();
        if (busy || !window.VietRouteForms.validate(form)) return;
        criteria = { seats: form.elements.seats.value };
        if (form.elements.date.value) criteria.date = form.elements.date.value;
        for (const name of ['carrierId', 'vehicleTypeId', 'minPrice', 'maxPrice', 'fromTime', 'toTime'])
            if (form.elements[name].value) criteria[name] = form.elements[name].value;
        for (const picker of pickers) {
            if (picker.province.value) criteria[picker.side + 'ProvinceId'] = picker.province.value;
            if (picker.ward.value) criteria[picker.side + 'WardId'] = picker.ward.value;
            if (picker.select.value) criteria[picker.side + 'LocationId'] = picker.select.value;
        }
        void perform(() => load({ ...pager.query, page: 0 }));
    });
    for (const picker of pickers) {
        picker.province.addEventListener('change', () => perform(() => findWards(picker)));
        picker.ward.addEventListener('change', () => perform(() => findPlaces(picker)));
    }
    node('journey-refresh').addEventListener('click', () =>
        perform(async () => {
            selected = (await api.get(`/api/v1/trips/${selected.id}`, { timeout: 10000 })).data.data;
            await checkAvailability();
            detail();
        }),
    );
    root.dataset.initializing = 'true';
    void perform(async () => {
        try {
            const params = new URLSearchParams(location.search),
                carrierId = Number(params.get('carrierId')),
                hasCarrier = Number.isSafeInteger(carrierId) && carrierId > 0,
                tripId = Number(params.get('tripId'));
            if (hasCarrier) criteria.carrierId = carrierId;
            const [provinces, filterSets, carrier, page, access] = await window.VietRouteRequests.allReads([
                choices('/api/v1/categories', { refType: 'PROVINCE' }),
                window.VietRouteRequests.allReads(filters.map(fetchFilter)),
                hasCarrier ? api.get(`/api/v1/carriers/${carrierId}`, { timeout: 10000 }) : Promise.resolve(null),
                fetchPage(pager.query),
                labels.authenticated === 'true' ? window.VietRouteAccess.load('MY_BOOKING') : Promise.resolve(null),
            ]);
            for (const picker of pickers) {
                picker.province.replaceChildren(
                    option('', labels.choose),
                    ...provinces.map((item) => option(item.id, item.name)),
                );
                picker.ward.replaceChildren(option('', labels.all));
                picker.select.replaceChildren(option('', labels.all));
                picker.wardsReady = false;
                picker.ready = false;
            }
            for (const { filter, items } of filterSets)
                filter.select.replaceChildren(
                    option('', labels.all),
                    ...items.map((item) => option(item.id, item.name)),
                );
            if (carrier?.data?.data) {
                const info = carrier.data.data,
                    select = form.elements.carrierId;
                if (!Array.from(select.options).some((item) => item.value === String(carrierId)))
                    select.append(option(info.id, `${info.name} · ${info.code}`));
                select.value = String(carrierId);
                setFilterOpen(true);
            }
            if (access)
                mayBook =
                    access.targets.includes('GET /my-bookings') && access.targets.includes('POST /api/v1/my-bookings');
            renderPage(page);
            if (Number.isSafeInteger(tripId) && tripId > 0) await open(tripId, null);
        } finally {
            delete root.dataset.initializing;
        }
    });
})();
