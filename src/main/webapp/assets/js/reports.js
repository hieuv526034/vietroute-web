/* Tổng hợp server theo ngày khởi hành; không cộng tiền/chỗ từ trang đơn đang hiển thị. */
(() => {
    'use strict';
    const root = document.getElementById('report-workspace');
    if (!root) return;
    const node = (id) => document.getElementById(id),
        { api, feedback, failure } = window.VietRoute,
        labels = root.dataset,
        form = node('report-form'),
        locale = document.documentElement.lang.startsWith('en') ? 'en-GB' : 'vi-VN',
        path = '/api/v1/admin/reports',
        tabs = window.VietRouteUI.tabs(node('report-results'));
    let busy = false,
        allowed = false;
    const text = (tag, value) => {
        const element = document.createElement(tag);
        element.textContent = String(value ?? '');
        return element;
    };
    const sync = () => {
        node('report-controls').disabled = busy || !allowed;
    };
    const invalidate = () => {
        node('report-results').hidden = true;
        node('report-snapshot').textContent = '';
    };
    const perform = async (action) => {
        if (busy) return;
        busy = true;
        root.setAttribute('aria-busy', 'true');
        node('report-status').textContent = labels.loading;
        const feedbackId = 'report-feedback';
        feedback('', false, feedbackId);
        sync();
        try {
            await action();
        } catch (error) {
            if ([401, 403].includes(error.response?.status)) node('report-carrier').replaceChildren();
            failure(error, feedbackId);
        } finally {
            busy = false;
            root.setAttribute('aria-busy', 'false');
            node('report-status').textContent = '';
            sync();
        }
    };
    const findCarriers = async () => {
        const items = await window.VietRouteTable.readOptions(
            async (paging) => (await api.get(path + '/carriers', { params: paging, timeout: 10000 })).data.data,
        );
        const select = node('report-carrier'),
            options = [text('option', labels.all)];
        options[0].value = '';
        for (const item of items) {
            const option = text('option', `${item.code} · ${item.name}`);
            option.value = String(item.id);
            options.push(option);
        }
        select.replaceChildren(...options);
    };
    const statusColor = (status) =>
        ({
            OPEN: '#126b55',
            CONFIRMED: '#126b55',
            IN_PROGRESS: '#d97706',
            PENDING: '#d97706',
            COMPLETED: '#0284c7',
            DRAFT: '#64748b',
            CANCELLED: '#e11d48',
            REJECTED: '#e11d48',
        })[status] || '#126b55';
    const buildBarCard = (title, items, formatValue) => {
        const card = document.createElement('section');
        card.className = 'vr-chart-card';
        card.append(text('h3', title));
        const list = document.createElement('div');
        list.className = 'vr-hbar-list';
        const max = Math.max(1, ...items.map((item) => Math.abs(Number(item.value || 0))));
        for (const item of items) {
            const row = document.createElement('div');
            row.className = 'vr-hbar-row';
            const meta = document.createElement('div');
            meta.className = 'vr-hbar-meta';
            meta.append(text('span', item.label), text('strong', formatValue(item.value)));
            const track = document.createElement('div');
            track.className = 'vr-hbar-track';
            const fill = document.createElement('div');
            fill.className = 'vr-hbar-fill';
            fill.style.width = `${Math.min(100, Math.round((Math.abs(Number(item.value || 0)) * 100) / max))}%`;
            fill.style.background = item.color;
            track.append(fill);
            row.append(meta, track);
            list.append(row);
        }
        card.append(list);
        return card;
    };
    const load = async () => {
        // Ẩn snapshot cũ ngay khi đổi điều kiện để lỗi không gắn số cũ với khoảng ngày mới.
        node('report-results').hidden = true;
        node('report-snapshot').textContent = '';
        const result = (
            await api.get(path, {
                params: {
                    fromDate: form.elements.fromDate.value,
                    toDate: form.elements.toDate.value,
                    ...(form.elements.carrierId.value ? { carrierId: form.elements.carrierId.value } : {}),
                },
                timeout: 15000,
            })
        ).data.data;
        for (const element of root.querySelectorAll('[data-metric]')) {
            element.textContent = new Intl.NumberFormat(
                locale,
                element.hasAttribute('data-money') ? { style: 'currency', currency: 'VND' } : {},
            ).format(result[element.dataset.metric]);
        }
        for (const kind of ['trips', 'bookings']) {
            node(`report-${kind}`).replaceChildren(
                ...result[kind].map((item) => {
                    const row = text('tr', ''),
                        key = item.status.toLowerCase().replace(/_([a-z])/g, (_, letter) => letter.toUpperCase());
                    row.append(
                        text('td', labels[key] || item.status),
                        text('td', new Intl.NumberFormat(locale).format(item.count)),
                    );
                    return row;
                }),
            );
        }
        const opsCharts = node('report-ops-charts');
        if (opsCharts) {
            const countFmt = (v) => new Intl.NumberFormat(locale).format(v);
            opsCharts.replaceChildren(
                ...['trips', 'bookings'].map((kind) => {
                    const heading =
                        root.querySelector(`#report-${kind}`)?.closest('div.table-responsive')?.previousElementSibling
                            ?.textContent || kind;
                    return buildBarCard(
                        heading,
                        (result[kind] || []).map((item) => {
                            const key = item.status
                                .toLowerCase()
                                .replace(/_([a-z])/g, (_, letter) => letter.toUpperCase());
                            return {
                                label: labels[key] || item.status,
                                value: item.count,
                                color: statusColor(item.status),
                            };
                        }),
                        countFmt,
                    );
                }),
            );
        }
        const moneyChart = node('report-money-chart');
        if (moneyChart) {
            const moneyFmt = (v) => new Intl.NumberFormat(locale, { style: 'currency', currency: 'VND' }).format(v);
            const metricItems = Array.from(root.querySelectorAll('#report-money [data-metric]')).map((el) => ({
                label: el.previousElementSibling?.textContent || el.dataset.metric,
                value: Number(result[el.dataset.metric] || 0),
                color:
                    el.dataset.metric === 'refundOutstanding' || el.dataset.metric === 'refundedAmount'
                        ? '#e11d48'
                        : el.dataset.metric === 'netAmount'
                          ? '#0284c7'
                          : '#126b55',
            }));
            moneyChart.replaceChildren(
                buildBarCard(node('report-money-tab')?.textContent || '', metricItems, moneyFmt),
            );
        }
        node('report-snapshot').textContent =
            `${result.fromDate} → ${result.toDate} · ${labels.asOf}: ${new Intl.DateTimeFormat(locale, { dateStyle: 'short', timeStyle: 'medium', timeZone: 'Asia/Ho_Chi_Minh' }).format(new Date(result.asOf))}`;
        node('report-results').hidden = false;
    };
    form.addEventListener('submit', (event) => {
        event.preventDefault();
        if (allowed && window.VietRouteForms.validate(form)) void perform(load);
    });
    for (const name of ['fromDate', 'toDate'])
        form.elements[name].addEventListener('input', () => {
            window.VietRouteForms.clear(form);
            invalidate();
        });
    form.elements.carrierId.addEventListener('change', invalidate);
    void perform(async () => {
        const capability = await window.VietRouteAccess.load('REPORT');
        allowed = capability.targets.includes(`GET ${path}`) && capability.targets.includes(`GET ${path}/carriers`);
        if (!allowed) {
            feedback(labels.noRead, false, 'report-feedback');
            return;
        }
        await findCarriers();
        await load();
        tabs.select('report-operations');
    });
})();
