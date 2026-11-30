/* CRUD staff: chỉ gửi field cho phép, giữ draft/version khi lỗi và dùng capability target + backend scope. */
(() => {
    'use strict';
    const root = document.getElementById('fleet-workspace');
    if (!root) return;
    const node = (id) => document.getElementById(id);
    const { api, mutate, feedback, failure } = window.VietRoute;
    const tables = window.VietRouteTable;
    const labels = root.dataset;
    const kind = labels.kind;
    const path = `/api/v1/admin/${kind}`;
    const form = node('fleet-form');
    const search = node('fleet-search');
    let busy = false;
    let selected = null;
    let capability = { targets: [] };
    const dialog = window.VietRouteUI.modal('fleet-dialog', { busy: () => busy });
    const accountForm = node('driver-account-form');
    let accountSelected = null;
    const accountDialog = accountForm
        ? window.VietRouteUI.modal('driver-account-dialog', {
              busy: () => busy,
              onClose: () => {
                  accountForm.reset();
                  window.VietRouteForms.clear(accountForm);
                  accountSelected = null;
              },
          })
        : null;
    const feedbackTarget = () =>
        accountDialog?.isOpen ? 'driver-account-feedback' : dialog.isOpen ? 'fleet-form-feedback' : 'fleet-feedback';
    const can = (method, suffix = '') => capability.targets.includes(`${method} ${path}${suffix}`);
    const pager = tables.pager('fleet', { busy: () => busy, onChange: (query) => perform(() => load(query)) });
    const text = (tag, value) => {
        const element = document.createElement(tag);
        element.textContent = String(value ?? '');
        return element;
    };
    const option = (value, label) => {
        const item = text('option', label);
        item.value = String(value);
        return item;
    };
    const empty = (message) => {
        const row = text('tr', '');
        const cell = text('td', message);
        cell.colSpan = kind === 'carriers' ? 6 : 7;
        row.append(cell);
        node('fleet-body').replaceChildren(row);
    };
    const syncActions = () => {
        node('fleet-create').hidden = !can('POST');
        node('fleet-create').disabled = busy || !can('POST');
    };
    const perform = async (action, { page = true } = {}) => {
        if (busy) return;
        busy = true;
        if (page) {
            root.setAttribute('aria-busy', 'true');
            node('fleet-controls').disabled = true;
            node('fleet-status').textContent = labels.loading;
        }
        node('fleet-dialog-controls').disabled = true;
        if (accountForm) node('driver-account-controls').disabled = true;
        node('fleet-conflict').hidden = true;
        const target = feedbackTarget();
        feedback('', false, target);
        try {
            await action();
        } catch (error) {
            if ([401, 403].includes(error.response?.status)) empty(labels.noRead);
            failure(error, feedbackTarget());
            node('fleet-conflict').hidden = error.response?.status !== 409;
        } finally {
            busy = false;
            if (page) {
                root.setAttribute('aria-busy', 'false');
                node('fleet-controls').disabled = false;
                node('fleet-status').textContent = '';
            }
            node('fleet-dialog-controls').disabled = false;
            if (accountForm) node('driver-account-controls').disabled = false;
            const modal = node('fleet-dialog');
            if (dialog.isOpen && (!modal.contains(document.activeElement) || document.activeElement === modal))
                form.querySelector('input:not(:disabled),select:not(:disabled)')?.focus();
            if (accountDialog?.isOpen && !node('driver-account-dialog').contains(document.activeElement))
                node('driver-account-title').focus();
            syncActions();
        }
    };
    const refreshCapability = async () => {
        capability = await window.VietRouteAccess.load(labels.feature);
        syncActions();
    };
    const render = (page) => {
        node('fleet-body').replaceChildren();
        for (const item of page.content) {
            const row = document.createElement('tr');
            const values =
                kind === 'carriers'
                    ? [item.code, item.name, item.phone, item.scopeId]
                    : kind === 'vehicles'
                      ? [item.code, item.carrierName, item.plateNumber, item.vehicleTypeName, item.capacity]
                      : [item.code, item.carrierName, item.name, item.phone, item.userId ?? labels.unlinked];
            for (const value of values) row.append(text('td', value));
            row.append(
                (tables.statusCell || ((label) => text('td', label)))(
                    item.active ? labels.active : labels.inactive,
                    item.active ? 'OPEN' : 'CANCELLED',
                ),
            );
            const actions = text('td', '');
            actions.className = 'table-actions';
            const group = text('div', '');
            group.className = 'row-actions';
            if (can('GET', '/{id}'))
                group.append(
                    tables.actionButton(`${labels.view}: ${item.code}`, 'view', (trigger) =>
                        perform(() => open(item, trigger, true), { page: false }),
                    ),
                );
            if (item.canUpdate && can('GET', '/{id}') && can('PUT', '/{id}'))
                group.append(
                    tables.actionButton(`${labels.edit}: ${item.code}`, 'edit', (trigger) =>
                        perform(() => open(item, trigger, false), { page: false }),
                    ),
                );
            if (kind === 'drivers' && !item.userId && item.canAssign && can('POST', '/{id}/account'))
                group.append(
                    tables.actionButton(
                        `${node('driver-account-dialog').dataset.title}: ${item.code}`,
                        'assign',
                        (trigger) => {
                            if (busy) return;
                            accountSelected = item;
                            accountForm.reset();
                            window.VietRouteForms.clear(accountForm);
                            feedback('', false, 'driver-account-feedback');
                            node('driver-account-profile').textContent =
                                `${item.code} · ${item.name} · ${item.carrierName}`;
                            accountDialog.open(trigger);
                        },
                    ),
                );
            if (!group.childNodes.length) group.textContent = '—';
            actions.append(group);
            row.append(actions);
            node('fleet-body').append(row);
        }
        if (!page.content.length) empty(labels.empty);
        pager.update(page);
    };
    const load = async (query = pager.query) => {
        if (!can('GET')) {
            empty(labels.noRead);
            return;
        }
        const params = {
            ...query,
            query: search.elements.query.value.trim(),
            ...(search.elements.active.value ? { active: search.elements.active.value } : {}),
        };
        const page = await tables.readPage(
            async (paging) => (await api.get(path, { params: { ...params, ...paging }, timeout: 10000 })).data.data,
            query,
        );
        render(page);
    };
    const choices = (url) =>
        tables.readOptions(async (paging) => (await api.get(url, { params: paging, timeout: 10000 })).data.data);
    const carrierChoices = async () => {
        const items = await choices(`${path}/carriers`);
        form.elements.carrierId.replaceChildren(
            option('', labels.choose),
            ...items.map((item) => option(item.id, `${item.code} · ${item.name}`)),
        );
    };
    const vehicleTypes = async () => {
        const select = form.elements.vehicleTypeId,
            current = select.selectedOptions[0];
        const items = await choices('/api/v1/categories?refType=VEHICLE_TYPE');
        const options = items.map((item) => option(item.id, item.name));
        if (current?.value && !items.some((item) => String(item.id) === current.value))
            options.unshift(option(current.value, current.textContent));
        select.replaceChildren(option('', labels.choose), ...options);
        if (current?.value) select.value = current.value;
    };
    const open = async (item, trigger, readOnly = false) => {
        const current = item ? (await api.get(`${path}/${item.id}`, { timeout: 10000 })).data.data : null;
        selected = current;
        form.reset();
        node('fleet-form-feedback').hidden = true;
        node('fleet-conflict').hidden = true;
        for (const name of ['code', 'name', 'phone', 'description', 'plateNumber', 'capacity', 'userId'])
            if (form.elements[name]) form.elements[name].value = current?.[name] ?? '';
        form.querySelectorAll('input,select,textarea').forEach((control) => {
            control.disabled = readOnly;
        });
        if (!readOnly) form.elements.code.disabled = Boolean(current);
        form.elements.active.checked = current?.active ?? true;
        if (kind !== 'carriers') {
            if (!readOnly) form.elements.carrierId.disabled = Boolean(current);
            form.elements.carrierId.replaceChildren(
                current ? option(current.carrierId, current.carrierName) : option('', labels.choose),
            );
            if (!current && !readOnly) await carrierChoices();
        }
        if (kind === 'vehicles') {
            form.elements.vehicleTypeId.replaceChildren(
                current ? option(current.vehicleTypeId, current.vehicleTypeName) : option('', '—'),
            );
            if (!readOnly) await vehicleTypes();
        }
        node('fleet-editor-title').textContent = readOnly ? labels.view : current ? labels.edit : labels.create;
        node('fleet-save').hidden = readOnly;
        (window.VietRouteUI?.setButtonText || ((el, txt) => (el.textContent = txt)))(
            node('fleet-save'),
            current ? labels.save : labels.create,
        );
        dialog.open(trigger);
        // Native dialog mở khi fieldset còn khóa; đặt focus ở frame sau khi perform đã mở lại controls.
        requestAnimationFrame(() => form.querySelector('input:not(:disabled),select:not(:disabled)')?.focus());
    };
    form.addEventListener('submit', (event) => {
        event.preventDefault();
        if (busy || !window.VietRouteForms.validate(form)) return;
        void perform(
            async () => {
                const data = form.elements;
                const body = { active: data.active.checked };
                if (kind !== 'vehicles')
                    Object.assign(body, { name: data.name.value.trim(), phone: data.phone.value.trim() });
                if (kind === 'carriers')
                    Object.assign(body, {
                        description: data.description.value.trim(),
                    });
                if (kind === 'vehicles')
                    Object.assign(body, {
                        plateNumber: data.plateNumber.value.trim().toUpperCase(),
                        vehicleTypeId: Number(data.vehicleTypeId.value),
                        capacity: Number(data.capacity.value),
                    });
                if (kind === 'drivers') body.userId = data.userId.value ? Number(data.userId.value) : null;
                if (selected) body.version = selected.version;
                else {
                    body.code = data.code.value.trim();
                    if (kind !== 'carriers') body.carrierId = Number(data.carrierId.value);
                }
                const result = await mutate(
                    `${path}${selected ? `/${selected.id}` : ''}`,
                    body,
                    selected ? 'put' : 'post',
                );
                node('fleet-dialog').close();
                selected = null;
                form.reset();
                feedback(result.data.message, true, 'fleet-feedback');
                await load({ ...pager.query, page: 0 });
            },
            { page: false },
        );
    });
    accountForm?.addEventListener('submit', (event) => {
        event.preventDefault();
        if (busy || !accountSelected || !window.VietRouteForms.validate(accountForm)) return;
        void perform(
            async () => {
                await mutate(`${path}/${accountSelected.id}/account`, {
                    username: accountForm.elements.username.value.trim(),
                    email: accountForm.elements.email.value.trim(),
                    password: accountForm.elements.password.value,
                    version: accountSelected.version,
                });
                node('driver-account-dialog').close();
                accountForm.reset();
                accountSelected = null;
                feedback(node('driver-account-dialog').dataset.created, true, 'fleet-feedback');
                await load();
            },
            { page: false },
        );
    });
    node('fleet-create').addEventListener('click', (event) => {
        if (can('POST')) void perform(() => open(null, event.currentTarget), { page: false });
    });
    node('fleet-refresh').addEventListener('click', () =>
        perform(async () => {
            await refreshCapability();
            await load();
        }),
    );
    search.addEventListener('submit', (event) => {
        event.preventDefault();
        if (window.VietRouteForms.validate(search)) void perform(() => load({ ...pager.query, page: 0 }));
    });
    void perform(async () => {
        await refreshCapability();
        await load();
    });
})();
