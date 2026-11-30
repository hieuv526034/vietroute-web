/* Tab/modal dùng chung: chỉ điều khiển trình bày; không cấp quyền hay giữ token/dữ liệu nghiệp vụ. */
(() => {
    'use strict';
    const groups = new WeakMap();
    const tabs = (root) => {
        if (groups.has(root)) {
            return groups.get(root);
        }
        const buttons = Array.from(root.querySelectorAll('[data-tab-target]'));
        let active = (
            buttons.find((button) => !button.hidden && button.getAttribute('aria-selected') === 'true') ||
            buttons.find((button) => !button.hidden)
        )?.dataset.tabTarget;
        const sync = () => {
            if (!buttons.some((button) => !button.hidden && button.dataset.tabTarget === active)) {
                active = buttons.find((button) => !button.hidden)?.dataset.tabTarget;
            }
            for (const button of buttons) {
                const selected = !button.hidden && button.dataset.tabTarget === active;
                const panel = document.getElementById(button.dataset.tabTarget);
                button.setAttribute('role', 'tab');
                button.setAttribute('aria-selected', String(selected));
                button.setAttribute('aria-controls', panel.id);
                button.tabIndex = selected ? 0 : -1;
                panel.setAttribute('role', 'tabpanel');
                panel.setAttribute('aria-labelledby', button.id);
                panel.tabIndex = 0;
                panel.hidden = !selected;
            }
        };
        const select = (id, focus = false) => {
            const button = buttons.find((item) => !item.hidden && item.dataset.tabTarget === id);
            if (!button || button.disabled || root.closest('[aria-busy="true"]')) {
                return;
            }
            active = id;
            sync();
            if (focus) {
                button.focus();
            }
        };
        for (const button of buttons) {
            button.addEventListener('click', () => select(button.dataset.tabTarget));
            button.addEventListener('keydown', (event) => {
                const available = buttons.filter((item) => !item.hidden && !item.disabled);
                const index = available.indexOf(button);
                let next;
                if (event.key === 'ArrowRight') next = available[(index + 1) % available.length];
                if (event.key === 'ArrowLeft') next = available[(index - 1 + available.length) % available.length];
                if (event.key === 'Home') next = available[0];
                if (event.key === 'End') next = available[available.length - 1];
                if (next) {
                    event.preventDefault();
                    select(next.dataset.tabTarget, true);
                }
            });
        }
        const controller = {
            select,
            show(id, visible) {
                const button = buttons.find((item) => item.dataset.tabTarget === id);
                if (button) button.hidden = !visible;
                sync();
            },
        };
        groups.set(root, controller);
        sync();
        return controller;
    };
    const initializeTabs = (scope = document) => scope.querySelectorAll('[data-tabs]').forEach(tabs);

    // Dialog native giữ focus bên trong. Không cho đóng khi request đang gửi; đóng xong trả focus về nút mở.
    const modal = (id, { busy = () => false, onClose = () => {} } = {}) => {
        const dialog = document.getElementById(id);
        let opener;
        const close = () => {
            if (!busy() && dialog.open) dialog.close();
        };
        // Khóa fieldset có thể làm browser đưa focus ra body. Giữ tại tiêu đề, không cướp focus đang ở trong modal.
        const focus = () => {
            if (dialog.open && !dialog.contains(document.activeElement)) {
                const heading = dialog.querySelector('h2');
                if (heading) {
                    heading.tabIndex = -1;
                    heading.focus();
                }
            }
        };
        dialog.querySelectorAll('[data-dialog-close]').forEach((button) => button.addEventListener('click', close));
        dialog.addEventListener('cancel', (event) => {
            if (busy()) event.preventDefault();
        });
        dialog.addEventListener('close', () => {
            onClose();
            if (opener?.isConnected && !opener.disabled) opener.focus();
        });
        return {
            open(trigger = document.activeElement) {
                if (!dialog.open) {
                    opener = trigger;
                    dialog.showModal();
                    focus();
                }
            },
            close,
            focus,
            get isOpen() {
                return dialog.open;
            },
        };
    };
    const iconBase = document.querySelector('meta[name="app-base"]')?.content || '';
    const inferButtonIcon = (button) => {
        const id = button.id || '';
        if (
            button.hasAttribute('data-dialog-close') ||
            id === 'booking-reject' ||
            button.classList.contains('button-danger')
        )
            return button.classList.contains('button-danger') ? 'trash' : 'close';
        if (button.classList.contains('guide-trigger')) return 'info';
        if (id.endsWith('-refresh') || id === 'category-clear-search' || id === 'journal-reset') return 'refresh';
        if (id === 'journey-filter-toggle') return 'filter';
        if (id === 'logout-button') return 'logout';
        if (id === 'password-open') return 'key';
        if (id === 'profile-open' || id.endsWith('-edit')) return 'edit';
        if (id === 'trip-schedule') return 'calendar';
        if (id === 'home-workspace' || button.classList.contains('dashboard-open')) return 'arrow-right';
        if (id === 'booking-journey-link') return 'route';
        if (button.closest('#login-form') || id === 'journey-book') return 'login';
        if (id.startsWith('journal-') && (id.includes('curl') || id.includes('postman') || id.includes('copy')))
            return 'download';
        if (id.endsWith('-create') || id === 'route-add-stop') return 'plus';
        if (
            id.endsWith('-save') ||
            id === 'booking-submit' ||
            id === 'booking-confirm' ||
            id === 'trip-open' ||
            id === 'trip-notice' ||
            id === 'driver-trip-progress'
        )
            return 'check';
        if (id === 'account-state-open' || id === 'account-state-save') return 'shield';
        if (button.classList.contains('journey-stop-map')) return 'map';
        if (
            button.closest('#carrier-cards, #public-carrier-cards') ||
            id.endsWith('-view') ||
            button.dataset.journeySelect != null
        )
            return 'eye';
        if (button.closest('.route-stop-row')) {
            const text = button.textContent.trim().toLowerCase();
            if (text.includes('lên') || text === 'up') return 'arrow-up';
            if (text.includes('xuống') || text === 'down') return 'arrow-down';
            return 'trash';
        }
        const form = button.closest('form');
        if (button.type === 'submit' || button.matches('[type="submit"]')) {
            if (
                form &&
                form.matches(
                    '.table-filter, .record-search, .trip-filters, .accounts-filter, .journal-filters, .journey-form, #category-search, #public-carrier-search',
                )
            )
                return form.id.includes('filter') || button.textContent.trim().toLowerCase().includes('lọc')
                    ? 'filter'
                    : 'search';
            return 'check';
        }
        if (button.closest('.picker-search')) return 'search';
        if (button.getAttribute('href')?.includes('/journeys')) return 'coach';
        const label = button.textContent.trim().toLowerCase();
        if (label.includes('tìm') || label.includes('search')) return 'search';
        if (label.includes('lọc') || label.includes('filter')) return 'filter';
        if (label.includes('mới') || label.includes('thêm') || label.includes('tạo') || label.includes('create'))
            return 'plus';
        if (label.includes('xem') || label.includes('chi tiết') || label.includes('view')) return 'eye';
        if (label.includes('xóa') || label.includes('hủy') || label.includes('remove') || label.includes('cancel'))
            return 'trash';
        if (label.includes('bản đồ') || label.includes('map')) return 'map';
        return 'check';
    };
    const decorateButton = (button) => {
        if (
            !button ||
            button.nodeType !== 1 ||
            !button.matches('.button, .guide-trigger') ||
            button.matches(
                '.icon-button, .dialog-close, .page-link, [role="tab"], .navigation-trigger, #mobile-menu-trigger, .category-expand, .auth-card .button, .site-header .button',
            ) ||
            button.classList.contains('has-vr-icon')
        )
            return;
        const labelText = button.textContent.trim();
        if (labelText && !button.getAttribute('aria-label')) button.setAttribute('aria-label', labelText);
        if (labelText && !button.title) button.title = labelText;
        if (button.classList.contains('guide-trigger')) {
            const labelSpan = button.querySelector('span:not(.guide-icon)');
            if (labelSpan) labelSpan.classList.add('vr-btn-label');
            button.classList.add('has-vr-icon');
            return;
        }
        const existingSvg = button.querySelector('svg');
        if (existingSvg) {
            existingSvg.setAttribute('aria-hidden', 'true');
            const span = button.querySelector('span:not([aria-hidden])');
            if (span) span.classList.add('vr-btn-label');
            button.classList.add('has-vr-icon');
            return;
        }
        const visibleNodes = Array.from(button.childNodes).filter(
            (child) => !(child.nodeType === 1 && child.getAttribute('aria-hidden') === 'true'),
        );
        const label = document.createElement('span');
        label.className = 'vr-btn-label';
        for (const child of visibleNodes) label.append(child);
        const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
        svg.setAttribute('viewBox', '0 0 24 24');
        svg.setAttribute('aria-hidden', 'true');
        svg.classList.add('vr-btn-svg');
        const use = document.createElementNS('http://www.w3.org/2000/svg', 'use');
        use.setAttribute('href', `${iconBase}/assets/icons/ui.svg#${inferButtonIcon(button)}`);
        svg.append(use);
        button.prepend(svg, label);
        button.classList.add('has-vr-icon');
    };
    const decorateButtons = (scope = document) => {
        if (!scope || typeof scope.querySelectorAll !== 'function') return;
        if (scope.nodeType === 1 && scope.matches?.('.button, .guide-trigger')) decorateButton(scope);
        scope.querySelectorAll('.button, .guide-trigger').forEach(decorateButton);
    };
    const setButtonText = (button, value) => {
        if (!button) return;
        const text = String(value ?? '');
        const target = button.querySelector?.('.vr-btn-label') || button;
        target.textContent = text;
        if (text) {
            button.setAttribute('aria-label', text);
            button.title = text;
        }
    };
    window.VietRouteUI = Object.freeze({ tabs, initializeTabs, modal, decorateButtons, setButtonText });
    initializeTabs();
    decorateButtons();
    if (typeof MutationObserver === 'function' && document.body) {
        new MutationObserver((records) => {
            for (const record of records)
                for (const node of record.addedNodes) if (node.nodeType === 1) decorateButtons(node);
        }).observe(document.body, { childList: true, subtree: true });
    }
})();
