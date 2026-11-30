/* Dashboard chỉ đọc API nghiệp vụ hiện hành; không cộng dữ liệu ngoài scope hoặc tự gửi mutation. */
((factory) => {
    const dashboard = factory();
    if (typeof module === 'object' && module.exports) module.exports = dashboard;
    else {
        window.VietRouteDashboard = dashboard;
        dashboard.mount();
    }
})(() => {
    'use strict';
    const permitted = (capabilities, target) => capabilities.some((row) => row.targets.includes(target));
    const plan = (capabilities) => {
        const result = [];
        if (permitted(capabilities, 'GET /api/v1/my-bookings')) result.push('customer');
        if (permitted(capabilities, 'GET /api/v1/driver/trips')) result.push('driver');
        if (permitted(capabilities, 'GET /api/v1/admin/reports')) result.push('report');
        if (permitted(capabilities, 'GET /api/v1/admin/bookings')) result.push('staff');
        return result;
    };
    const dateRange = (now = new Date()) => {
        const today = new Intl.DateTimeFormat('en-CA', {
            timeZone: 'Asia/Ho_Chi_Minh',
            year: 'numeric',
            month: '2-digit',
            day: '2-digit',
        }).format(now);
        const [year, month] = today.split('-').map(Number);
        const end = new Date(Date.UTC(year, month + 1, 0)).toISOString().slice(0, 10);
        return { today, fromDate: today.slice(0, 7) + '-01', toDate: end };
    };
    const mount = () => {
        const root = document.getElementById('business-dashboard');
        if (!root) return;
        const { api, route, failure, feedback } = window.VietRoute,
            labels = root.dataset;
        const refresh = document.getElementById('dashboard-refresh'),
            metrics = document.getElementById('dashboard-metrics'),
            tasks = document.getElementById('dashboard-tasks');
        let busy = false;
        const node = (tag, value, className) => {
            const element = document.createElement(tag);
            element.textContent = String(value ?? '');
            if (className) element.className = className;
            return element;
        };
        const number = (value) =>
            new Intl.NumberFormat(document.documentElement.lang === 'en' ? 'en-GB' : 'vi-VN').format(value);
        const money = (value) =>
            new Intl.NumberFormat(document.documentElement.lang === 'en' ? 'en-GB' : 'vi-VN', {
                style: 'currency',
                currency: 'VND',
                maximumFractionDigits: 0,
            }).format(value);
        const time = (value) =>
            new Intl.DateTimeFormat(document.documentElement.lang === 'en' ? 'en-GB' : 'vi-VN', {
                dateStyle: 'medium',
                timeStyle: 'short',
                timeZone: 'Asia/Ho_Chi_Minh',
            }).format(new Date(value));
        const svgIcon = (name) => {
            if (typeof document.createElementNS !== 'function') return null;
            const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
            svg.setAttribute('class', 'ui-icon dashboard-metric-icon');
            svg.setAttribute('viewBox', '0 0 24 24');
            svg.setAttribute('aria-hidden', 'true');
            const use = document.createElementNS('http://www.w3.org/2000/svg', 'use');
            const base =
                (typeof document.querySelector === 'function' &&
                    document.querySelector('meta[name="app-base"]')?.content) ||
                '';
            use.setAttribute('href', `${base}/assets/icons/ui.svg#${name}`);
            svg.append(use);
            return svg;
        };
        const metricIcons = ['coach', 'ticket', 'wallet', 'carrier'];
        let metricIndex = 0;
        let metricSink = metrics;
        let taskSink = tasks;
        const metric = (label, value, note = '', iconName = null, tone = 'mint') => {
            const card = node('article', '', 'panel dashboard-metric');
            card.dataset.tone = tone;
            const heading = node('h3', label);
            const icon = svgIcon(iconName || metricIcons[metricIndex++ % metricIcons.length]);
            if (icon) {
                const badge = node('span', '', 'dashboard-metric-badge');
                badge.append(icon);
                heading.append(badge);
            }
            card.append(heading, node('strong', value), node('p', note, 'muted'));
            metricSink.push ? metricSink.push(card) : metricSink.append(card);
        };
        const section = (title, page, canView) => {
            const card = node('section', '', 'panel dashboard-task');
            card.append(node('h2', title));
            if (canView) {
                const link = node('a', labels.open, 'button button-small button-outline dashboard-open');
                link.href = route(page);
                card.append(link);
            }
            taskSink.push ? taskSink.push(card) : taskSink.append(card);
            return card;
        };
        const rows = (card, items, kind) => {
            if (!items.length) {
                card.append(node('p', labels.empty, 'muted'));
                return;
            }
            const list = node('ul', '', 'dashboard-records');
            for (const item of items) {
                const line = node('li');
                const badge = node(
                    'span',
                    { OPEN: labels.openStatus, IN_PROGRESS: labels.inProgress }[item.status] ||
                        labels[item.status.toLowerCase()] ||
                        item.status,
                    'status-chip',
                );
                badge.dataset.status = item.status;
                line.append(
                    node('strong', kind === 'trip' ? item.code : item.code + ' · ' + item.tripCode),
                    badge,
                    node(
                        'p',
                        kind === 'trip'
                            ? (document.documentElement.lang === 'en' ? item.nameEn : item.nameVi) +
                                  ' · ' +
                                  time(item.departureAt)
                            : (document.documentElement.lang === 'en' ? item.pickupNameEn : item.pickupNameVi) +
                                  ' → ' +
                                  (document.documentElement.lang === 'en' ? item.dropoffNameEn : item.dropoffNameVi) +
                                  ' · ' +
                                  time(item.pickupAt),
                    ),
                );
                list.append(line);
            }
            card.append(list);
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
            })[status] || '#64748b';
        const statusLabel = (status) =>
            ({ OPEN: labels.openStatus, IN_PROGRESS: labels.inProgress })[status] ||
            labels[status.toLowerCase()] ||
            status;
        const renderBreakdown = (title, items) => {
            const total = items.reduce((sum, item) => sum + Number(item.count || 0), 0);
            const block = node('div', '', 'vr-chart-group');
            const head = node('div', '', 'vr-chart-head');
            head.append(node('strong', title), node('span', number(total), 'muted'));
            const track = node('div', '', 'vr-stacked-bar');
            const legend = node('div', '', 'vr-chart-legend');
            for (const item of items) {
                const count = Number(item.count || 0);
                const pct = total > 0 ? Math.round((count * 100) / total) : 0;
                const color = statusColor(item.status);
                if (count > 0 && total > 0) {
                    const seg = node('span', '', 'vr-stacked-seg');
                    seg.style.width = `${(count * 100) / total}%`;
                    seg.style.background = color;
                    seg.title = `${statusLabel(item.status)}: ${number(count)} (${pct}%)`;
                    track.append(seg);
                }
                const pill = node('span', '', 'vr-legend-item');
                const dot = node('span', '', 'vr-legend-dot');
                dot.style.background = color;
                pill.append(dot, node('span', `${statusLabel(item.status)}: ${number(count)} (${pct}%)`));
                legend.append(pill);
            }
            block.append(head, track, legend);
            return block;
        };
        const get = async (path, params = {}) => (await api.get(path, { params, timeout: 15000 })).data.data;
        const load = async () => {
            if (busy) return;
            busy = true;
            refresh.disabled = true;
            root.setAttribute('aria-busy', 'true');
            feedback('', false, 'dashboard-feedback');
            document.getElementById('dashboard-status').textContent = labels.loading;
            const stagedMetrics = [];
            const stagedTasks = [];
            const stagedFailures = [];
            metricIndex = 0;
            metricSink = stagedMetrics;
            taskSink = stagedTasks;
            try {
                const user = await get('/api/v1/auth/me');
                if (user.mustChangePassword) {
                    window.location.assign(route('/account'));
                    return;
                }
                const capabilities = await get('/api/v1/auth/capabilities');
                // CUSTOMER/DRIVER là điều kiện nghiệp vụ owner/phân công, không được suy từ ADMIN có đủ permission.
                const sections = plan(capabilities);
                const views = (path) => permitted(capabilities, `GET ${path}`);
                const range = dateRange();
                // Đọc hết các section vào bộ đệm rồi mới gắn DOM một lần để tránh nhảy giao diện từng phần.
                for (const kind of sections) {
                    try {
                        if (kind === 'report') {
                            const report = await get('/api/v1/admin/reports', {
                                fromDate: range.fromDate,
                                toDate: range.toDate,
                            });
                            metric(labels.trips, number(report.tripCount), labels.cohort, 'coach', 'mint');
                            metric(labels.orders, number(report.bookingCount), labels.cohort, 'ticket', 'mint');
                            metric(labels.collected, money(report.paidAmount), labels.actualMoney, 'wallet', 'mint');
                            metric(labels.refundDue, money(report.refundOutstanding), labels.cohort, 'carrier', 'rose');
                            if (Array.isArray(report.trips) && Array.isArray(report.bookings)) {
                                const chartCard = section(labels.cohort, '/admin/reports', views('/admin/reports'));
                                chartCard.classList.add('dashboard-chart-card');
                                chartCard.append(
                                    renderBreakdown(labels.trips, report.trips),
                                    renderBreakdown(labels.orders, report.bookings),
                                );
                            }
                        } else if (kind === 'staff') {
                            const pending = await get('/api/v1/admin/bookings', { status: 'PENDING', size: 5 });
                            metric(labels.pending, number(pending.totalElements), labels.scope, 'ticket', 'amber');
                            const card = section(
                                labels.toProcess,
                                '/operations/bookings',
                                views('/operations/bookings'),
                            );
                            rows(card, pending.content, 'booking');
                        } else if (kind === 'driver') {
                            const active = await get('/api/v1/driver/trips', { status: 'IN_PROGRESS', size: 5 });
                            const today = await get('/api/v1/driver/trips', { date: range.today, size: 5 });
                            const open = await get('/api/v1/driver/trips', { status: 'OPEN', size: 5 });
                            metric(labels.running, number(active.totalElements), labels.assigned, 'steering', 'amber');
                            metric(labels.today, number(today.totalElements), range.today, 'clock', 'mint');
                            metric(labels.upcoming, number(open.totalElements), labels.assigned, 'coach', 'mint');
                            rows(
                                section(labels.running, '/driver/trips', views('/driver/trips')),
                                active.content,
                                'trip',
                            );
                            rows(section(labels.today, '/driver/trips', views('/driver/trips')), today.content, 'trip');
                            rows(
                                section(labels.upcoming, '/driver/trips', views('/driver/trips')),
                                open.content,
                                'trip',
                            );
                        } else {
                            const pending = await get('/api/v1/my-bookings', { status: 'PENDING', size: 1 });
                            const confirmed = await get('/api/v1/my-bookings', { status: 'CONFIRMED', size: 1 });
                            const recent = await get('/api/v1/my-bookings', { size: 5 });
                            metric(labels.myOrders, number(recent.totalElements), labels.owner, 'ticket', 'mint');
                            metric(labels.pending, number(pending.totalElements), labels.owner, 'clock', 'amber');
                            metric(labels.confirmed, number(confirmed.totalElements), labels.owner, 'shield', 'mint');
                            rows(
                                section(labels.recent, '/my-bookings', views('/my-bookings')),
                                recent.content,
                                'booking',
                            );
                        }
                    } catch (error) {
                        const card = section(labels.partial, '', false);
                        const box = node('div');
                        box.id = 'dashboard-' + kind + '-error';
                        box.setAttribute('role', 'alert');
                        card.append(box);
                        stagedFailures.push([error, box.id]);
                    }
                }
                if (!sections.length) stagedTasks.push(node('p', labels.noData, 'muted'));
                document.getElementById('dashboard-range').textContent = sections.includes('report')
                    ? labels.range + ' ' + range.fromDate + ' — ' + range.toDate
                    : '';
                metrics.replaceChildren();
                if (stagedMetrics.length) metrics.append(...stagedMetrics);
                tasks.replaceChildren();
                if (stagedTasks.length) tasks.append(...stagedTasks);
                for (const [error, boxId] of stagedFailures) failure(error, boxId);
                document.getElementById('dashboard-updated').textContent = labels.updated + ' ' + time(new Date());
            } catch (error) {
                metrics.replaceChildren();
                tasks.replaceChildren();
                failure(error, 'dashboard-feedback');
            } finally {
                metricSink = metrics;
                taskSink = tasks;
                busy = false;
                refresh.disabled = false;
                root.setAttribute('aria-busy', 'false');
                document.getElementById('dashboard-status').textContent = '';
            }
        };
        refresh.addEventListener('click', load);
        void load();
    };
    return Object.freeze({ plan, dateRange, mount });
});
