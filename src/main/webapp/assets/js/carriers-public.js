/* Tra cứu nhà xe công khai bằng projection riêng, không gọi API quản trị hoặc lưu dữ liệu vào storage. */
(() => {
    'use strict';
    const root = document.getElementById('public-carrier-workspace');
    if (!root) return;
    const node = (id) => document.getElementById(id),
        { api, feedback, failure } = window.VietRoute,
        tables = window.VietRouteTable,
        labels = root.dataset,
        form = node('public-carrier-search'),
        path = '/api/v1/carriers';
    let busy = false,
        selected = null;
    const modal = window.VietRouteUI.modal('public-carrier-dialog', { busy: () => busy }),
        pager = tables.pager('public-carrier', { busy: () => busy, onChange: (query) => perform(() => load(query)) });
    const text = (tag, value) => {
        const item = document.createElement(tag);
        item.textContent = value ?? '';
        return item;
    };
    const phone = (value) => {
        const link = text('a', value);
        link.href = `tel:${value}`;
        return link;
    };
    const svgIcon = (name) => {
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
    const perform = async (action) => {
        if (busy) return;
        busy = true;
        root.setAttribute('aria-busy', 'true');
        node('public-carrier-controls').disabled = true;
        node('public-carrier-dialog-controls').disabled = true;
        node('public-carrier-status').textContent = labels.loading;
        const target = () => (modal.isOpen ? 'public-carrier-detail-feedback' : 'public-carrier-feedback');
        feedback('', false, target());
        try {
            await action();
        } catch (error) {
            failure(error, target());
        } finally {
            busy = false;
            root.setAttribute('aria-busy', 'false');
            node('public-carrier-controls').disabled = false;
            node('public-carrier-dialog-controls').disabled = false;
            node('public-carrier-status').textContent = '';
        }
    };
    const detail = async (id) => {
        selected = (await api.get(`${path}/${id}`, { timeout: 10000 })).data.data;
        const base = document.querySelector('meta[name="app-base"]').content;
        node('public-carrier-trips').href =
            `${base}/journeys?lang=${document.documentElement.lang}&carrierId=${selected.id}`;
        const summary = node('public-carrier-summary');
        const hero = document.createElement('div');
        hero.className = 'carrier-detail-hero';
        const badge = document.createElement('div');
        badge.className = 'carrier-detail-badge';
        badge.append(svgIcon('carrier'));
        const heading = document.createElement('div');
        heading.className = 'carrier-detail-heading';
        const codePill = text('span', selected.code);
        codePill.className = 'carrier-detail-code';
        const nameEl = text('h3', selected.name);
        nameEl.className = 'carrier-detail-name';
        heading.append(codePill, nameEl);
        hero.append(badge, heading);

        const phoneCard = document.createElement('div');
        phoneCard.className = 'carrier-detail-item';
        const phoneIcon = document.createElement('span');
        phoneIcon.className = 'carrier-detail-item-icon';
        phoneIcon.append(svgIcon('phone'));
        const phoneMeta = document.createElement('div');
        phoneMeta.className = 'carrier-detail-item-body';
        const phoneLabel = text('span', labels.phone || '');
        phoneLabel.className = 'carrier-detail-label';
        const phoneLink = phone(selected.phone);
        phoneLink.className = 'carrier-detail-phone-link';
        phoneMeta.append(phoneLabel, phoneLink);
        phoneCard.append(phoneIcon, phoneMeta);

        const descCard = document.createElement('div');
        descCard.className = 'carrier-detail-desc';
        const descLabel = text('span', labels.description || '');
        descLabel.className = 'carrier-detail-label';
        const descBody = text('p', selected.description || '—');
        descBody.className = 'carrier-detail-desc-text';
        descCard.append(descLabel, descBody);

        summary.replaceChildren(hero, phoneCard, descCard);
    };
    const open = async (id, trigger) => {
        await detail(id);
        feedback('', false, 'public-carrier-detail-feedback');
        modal.open(trigger);
        requestAnimationFrame(() => node('public-carrier-dialog-title').focus());
    };
    const load = async (query = pager.query) => {
        const page = await tables.readPage(
            async (paging) =>
                (
                    await api.get(path, {
                        params: { query: form.elements.query.value.trim(), ...paging },
                        timeout: 10000,
                    })
                ).data.data,
            query,
        );
        const body = node('public-carrier-body');
        const cards = node('public-carrier-cards');
        body.replaceChildren();
        if (cards) cards.replaceChildren();
        const cardIcons = ['carrier', 'limousine', 'coach'];
        let cardIdx = 0;
        for (const item of page.content) {
            const row = text('tr', ''),
                contact = text('td', ''),
                actions = text('td', '');
            contact.append(phone(item.phone));
            actions.className = 'table-actions';
            actions.append(
                tables.actionButton(`${labels.view}: ${item.name}`, 'view', (trigger) =>
                    perform(() => open(item.id, trigger)),
                ),
            );
            row.append(text('td', item.code), text('td', item.name), contact, actions);
            body.append(row);

            if (cards) {
                const card = document.createElement('article');
                card.className = 'carrier-public-card';
                const head = document.createElement('div');
                head.className = 'carrier-public-head';
                const badge = document.createElement('div');
                badge.className = 'journey-vehicle-badge';
                badge.append(svgIcon(cardIcons[cardIdx++ % cardIcons.length]));
                const titleBox = document.createElement('div');
                titleBox.append(text('h3', item.name), text('span', item.code));
                head.append(badge, titleBox);
                const foot = document.createElement('div');
                foot.className = 'carrier-public-foot';
                const call = phone(item.phone);
                call.className = 'carrier-public-phone';
                call.prepend(svgIcon('phone'));
                const viewBtn = text('button', labels.view);
                viewBtn.type = 'button';
                viewBtn.className = 'button button-small';
                viewBtn.addEventListener('click', () => perform(() => open(item.id, viewBtn)));
                foot.append(call, viewBtn);
                card.append(head, foot);
                cards.append(card);
            }
        }
        if (!page.content.length) {
            const row = text('tr', ''),
                cell = text('td', labels.empty);
            cell.colSpan = 4;
            row.append(cell);
            body.append(row);
            if (cards) {
                const emptyBox = text('div', labels.empty);
                emptyBox.className = 'journey-empty-card';
                cards.replaceChildren(emptyBox);
            }
        }
        pager.update(page);
    };
    form.addEventListener('submit', (event) => {
        event.preventDefault();
        if (window.VietRouteForms.validate(form)) void perform(() => load({ ...pager.query, page: 0 }));
    });
    node('public-carrier-refresh').addEventListener('click', () => perform(() => load()));
    void perform(async () => {
        await load();
        const id = Number(new URLSearchParams(location.search).get('carrierId'));
        if (Number.isSafeInteger(id) && id > 0) await open(id, null);
    });
})();
