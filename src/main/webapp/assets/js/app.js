/* Client dùng chung: chỉ sử dụng cookie HttpOnly, không lưu JWT hoặc mật khẩu trong trình duyệt. */
(() => {
    'use strict';
    const meta = (name) => document.querySelector(`meta[name="${name}"]`)?.content || '';
    const base = meta('app-base');
    const locale = meta('app-locale') || 'vi';
    const api = axios.create({ baseURL: base || '/', headers: { 'X-Locale': locale }, withCredentials: true });
    const captureTrigger = window.VietRouteRequests.attach(api);
    const runMutation = window.VietRouteRequests.singleFlight();
    const route = (path) => `${base}${path}?lang=${locale}`;
    const feedback = (message, success = false, id = 'form-feedback') => {
        const node = document.getElementById(id);
        if (!node) {
            return;
        }

        node.textContent = message; // Không đưa message từ server vào innerHTML.
        node.classList.toggle('success', success);
        node.hidden = !message;
    };

    const failure = (error, id) => {
        const data = error.response?.data;
        const lines = [data?.message || meta('app-network-error')];
        if (data?.code) {
            lines.push(`[${data.code}]`);
        }
        const scope =
            document.getElementById(id || 'form-feedback')?.closest('dialog') || document.querySelector('main');
        const controls =
            typeof scope?.querySelectorAll === 'function'
                ? Array.from(scope.querySelectorAll('input,select,textarea,[data-required-selection]'))
                : [];
        for (const field of data?.errors || []) {
            const input = controls.find(
                (node) => node.name === field.field || node.dataset.validationKey === field.field,
            );
            const label = input?.labels?.[0]?.textContent?.replace(/\*/g, '').trim() || field.field;
            lines.push(label ? `${label}: ${field.message}` : field.message);
        }

        if (data?.traceId) {
            lines.push(`${meta('app-request-label')}: ${data.traceId}`);
            if (meta('app-request-help')) {
                lines.push(meta('app-request-help'));
            }
        }

        feedback(lines.join('\n'), false, id);
        window.VietRouteForms.serverErrors(scope, data?.errors);
        if (error.response?.status === 401 && !document.getElementById('login-form')) {
            // Hết phiên phải báo rõ và giữ form/modal; chỉ điều hướng khi người dùng chủ động đăng nhập lại.
            const target = document.getElementById(id || 'form-feedback');
            if (target) {
                const link = document.createElement('a');
                link.href = route('/login');
                link.className = 'feedback-login';
                link.textContent = meta('app-login-action');
                target.append(document.createElement('br'), link);
            }
        }
    };
    // CSRF lấy trước mỗi mutation; không đọc cookie auth hoặc ghi token vào storage.
    const mutate = (path, body, method = 'post', options = {}) =>
        runMutation(`${method}:${path}`, async () => {
            const uiTrigger = captureTrigger();
            const uiSilent = options.uiSilent === true;
            const csrf = (await api.get('/api/v1/auth/csrf', { uiTrigger, uiSilent })).data.data;
            return api.request({
                url: path,
                method,
                data: body,
                uiTrigger,
                uiSilent,
                headers: { [csrf.headerName]: csrf.token },
            });
        });

    // Các màn hình mở rộng dùng cùng HTTP client và cơ chế CSRF/lỗi, không sao chép luồng xác thực.
    window.VietRoute = Object.freeze({ api, mutate, failure, feedback, route });

    const bindForm = (id, action, feedbackId = 'form-feedback') => {
        const form = document.getElementById(id);
        if (!form) {
            return;
        }

        form.addEventListener('submit', async (event) => {
            event.preventDefault();
            if (form.dataset.submitting === 'true') return;
            feedback('', false, feedbackId);
            if (!window.VietRouteForms.validate(form)) {
                return;
            }

            const button = form.querySelector('button[type="submit"]');
            // Lấy dữ liệu trước khi khóa fieldset, vì FormData bỏ các field đang disabled.
            const body = Object.fromEntries(new FormData(form));
            const controls = form.closest('.dialog-controls');
            form.dataset.submitting = 'true';
            if (controls) controls.disabled = true;
            const labelNode = button.querySelector?.('.vr-btn-label') || button;
            const label = labelNode.textContent;
            button.disabled = true;
            if (button.dataset.loading) {
                labelNode.textContent = button.dataset.loading;
            }

            try {
                await action(body, form);
            } catch (error) {
                if (form.dataset.navigating === 'true') {
                    delete form.dataset.navigating;
                    form.removeAttribute('aria-busy');
                    button.removeAttribute('data-request-loading');
                }
                failure(error, feedbackId);
            } finally {
                // Chuyển document có thể còn chờ server: giữ trạng thái bận để không đăng nhập lại lần hai.
                if (form.dataset.navigating !== 'true') {
                    button.disabled = false;
                    labelNode.textContent = label;
                    form.dataset.submitting = 'false';
                    if (controls) controls.disabled = false;
                }
            }
        });
    };

    bindForm('login-form', async (body, form) => {
        const payload = { ...body, rememberMe: Boolean(form.elements?.rememberMe?.checked) };
        const response = await mutate('/api/v1/auth/login', payload);
        const user = response.data.data.user;
        const button = form.querySelector('button[type="submit"]');
        const labelNode = button.querySelector?.('.vr-btn-label') || button;
        form.dataset.navigating = 'true';
        form.setAttribute('aria-busy', 'true');
        labelNode.textContent = button.dataset.redirecting;
        button.setAttribute('data-request-loading', 'true');
        feedback(form.dataset.redirecting, true);
        window.location.assign(route(user.mustChangePassword ? '/account' : '/dashboard'));
    });

    const loginForm = document.getElementById('login-form');
    if (loginForm) {
        const button = loginForm.querySelector('button[type="submit"]');
        const labelNode = button.querySelector?.('.vr-btn-label') || button;
        const idleLabel = labelNode.textContent;
        // Giữ dữ liệu đang hiển thị trong lúc server mở trang đích; chỉ xóa khi document thực sự rời màn hình.
        window.addEventListener('pagehide', () => loginForm.reset());
        // Back/forward cache có thể khôi phục document cũ; không giữ mật khẩu hoặc khóa nút vĩnh viễn.
        window.addEventListener('pageshow', (event) => {
            if (!event.persisted) return;
            loginForm.reset();
            delete loginForm.dataset.navigating;
            loginForm.dataset.submitting = 'false';
            loginForm.removeAttribute('aria-busy');
            button.disabled = false;
            button.removeAttribute('data-request-loading');
            labelNode.textContent = idleLabel;
            feedback('');
        });
    }

    let passwordChangedNotice = new URLSearchParams(window.location.search).get('passwordChanged') === 'true';
    const loadAccount = async () => {
        const node = document.getElementById('account-name');
        if (!node) {
            return;
        }

        try {
            const user = (await api.get('/api/v1/auth/me')).data.data;
            node.textContent = user.displayName;
            document.getElementById('account-username').textContent = user.username;
            document.getElementById('account-roles').textContent = user.roles.join(', ');
            document.getElementById('account-email').textContent = user.email || '—';
            document.getElementById('account-created').textContent = user.createdAt
                ? new Intl.DateTimeFormat(locale === 'vi' ? 'vi-VN' : 'en-GB', {
                      dateStyle: 'medium',
                      timeStyle: 'short',
                      timeZone: 'Asia/Ho_Chi_Minh',
                  }).format(new Date(user.createdAt))
                : '—';
            document.getElementById('initial-password').hidden = !user.mustChangePassword;
            // Query chỉ giữ thông báo qua lần tải trang; trạng thái mật khẩu/quyền vẫn phải đọc từ server.
            if (!user.mustChangePassword && passwordChangedNotice) {
                feedback(document.getElementById('form-feedback').dataset.passwordChanged, true);
                passwordChangedNotice = false;
            }
        } catch (error) {
            failure(error);
        }
    };

    const passwordForm = document.getElementById('password-form');
    if (passwordForm) {
        const passwordModal = window.VietRouteUI.modal('password-dialog', {
            busy: () => passwordForm.dataset.submitting === 'true',
            onClose: () => {
                passwordForm.reset();
                feedback('', false, 'password-feedback');
            },
        });
        document.getElementById('password-open').addEventListener('click', () => passwordModal.open());
    }
    bindForm(
        'password-form',
        async (body, form) => {
            const response = await mutate('/api/v1/auth/change-password', body);
            form.reset();
            feedback(response.data.message, true);
            document.getElementById('password-dialog').close();
            // Server đã thu hồi mọi token và xóa cookie; người dùng phải đăng nhập lại sau đổi mật khẩu.
            window.location.assign(route('/login'));
        },
        'password-feedback',
    );

    document.getElementById('logout-button')?.addEventListener('click', async (event) => {
        const button = event.currentTarget;
        if (button.dataset.submitting === 'true') return;
        button.dataset.submitting = 'true';
        button.disabled = true;
        try {
            await mutate('/api/v1/auth/logout', {});
            window.location.assign(route('/'));
        } catch (error) {
            failure(error);
        } finally {
            button.dataset.submitting = 'false';
            button.disabled = false;
        }
    });

    // Navigation đã gắn hành vi responsive/bàn phím trong navigation.js trước khi phát sự kiện sẵn sàng.
    document.dispatchEvent(new Event('vietroute-navigation-ready'));
    document.addEventListener('vietroute-profile-updated', (event) => {
        const user = event.detail;
        document.querySelectorAll('[data-user-name]').forEach((node) => {
            node.textContent = user.displayName;
        });
        document.querySelectorAll('[data-avatar-shell]').forEach((node) => {
            node.replaceChildren();
            node.textContent = user.username.slice(0, 1).toUpperCase();
        });
        void loadAccount();
    });

    void loadAccount();
})();

/* Quyền UI lấy cùng guard/policy backend. Lần gọi mới đọc lại DB, không dùng quyền lưu trong localStorage. */
window.VietRouteAccess = {
    async load() {
        const response = await window.VietRoute.api.get('/api/v1/auth/capabilities', { timeout: 10000 });
        const targets = [...new Set(response.data.data.flatMap((item) => item.targets))];
        return { view: targets.includes('GET ' + window.location.pathname), targets };
    },
};
