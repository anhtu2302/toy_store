(() => {
    const formatCurrency = (amount) => `${new Intl.NumberFormat('vi-VN').format(amount)}đ`;
    const updateHeaderCount = (count) => {
        document.querySelectorAll('.header-cart span').forEach((element) => {
            element.textContent = count;
        });
    };

    const request = async (url, method, csrfToken, csrfHeader, body) => {
        const headers = { 'Accept': 'application/json', [csrfHeader || 'X-CSRF-TOKEN']: csrfToken };
        if (body !== undefined) headers['Content-Type'] = 'application/json';
        const response = await fetch(url, {
            method,
            credentials: 'same-origin',
            headers,
            body: body === undefined ? undefined : JSON.stringify(body)
        });
        const contentType = response.headers.get('content-type') || '';
        if (response.redirected || response.status === 401 || response.status === 403 || !contentType.includes('application/json')) {
            window.location.href = '/dang-nhap';
            throw new Error('Vui lòng đăng nhập để thêm vào giỏ hàng.');
        }
        const payload = await response.json();
        if (!response.ok) throw new Error(payload.message || 'Không thể cập nhật giỏ hàng.');
        return payload;
    };

    const applyCart = (cart) => {
        updateHeaderCount(cart.itemCount);
        const subtotal = document.querySelector('[data-cart-subtotal]');
        if (subtotal) subtotal.textContent = formatCurrency(cart.subtotal);
        const rows = new Map((cart.items || []).map((item) => [item.toyCode, item]));
        document.querySelectorAll('[data-cart-item]').forEach((row) => {
            const item = rows.get(row.dataset.cartItem);
            if (!item) {
                row.remove();
                return;
            }
            const input = row.querySelector('[data-quantity-input]');
            const total = row.querySelector('.cart-line-total');
            if (input) input.value = item.quantity;
            if (total) total.textContent = formatCurrency(item.subTotal);
        });
        const layout = document.querySelector('.cart-layout');
        const empty = document.querySelector('.cart-empty');
        if (layout && empty) {
            layout.classList.toggle('d-none', cart.items.length === 0);
            empty.classList.toggle('d-none', cart.items.length !== 0);
        }
    };

    const showError = (message) => {
        const error = document.querySelector('#cart-error');
        if (error) {
            error.textContent = message;
            error.hidden = false;
        }
    };

    document.addEventListener('submit', async (event) => {
        const form = event.target.closest('[data-cart-add]');
        if (!form) return;
        event.preventDefault();
        const message = form.querySelector('.cart-action-message');
        const csrf = form.querySelector('input[name="_csrf"]');
        try {
            const response = await request(form.action, 'POST', csrf.value, 'X-CSRF-TOKEN', {
                toyCode: form.elements.toyCode.value,
                quantity: Number(form.elements.quantity.value)
            });
            updateHeaderCount(response.itemCount);
            if (message) {
                message.textContent = 'Đã thêm vào giỏ.';
                message.classList.add('is-success');
            }
        } catch (error) {
            if (message) message.textContent = error.message;
        }
    });

    document.addEventListener('click', async (event) => {
        const detailStep = event.target.closest('[data-detail-qty-step]');
        if (detailStep) {
            const form = detailStep.closest('form');
            const input = form ? form.querySelector('[data-detail-qty-input]') : null;
            if (input) {
                const max = Number(input.max) || 99;
                const next = Math.min(max, Math.max(1, Number(input.value || 1) + Number(detailStep.dataset.detailQtyStep)));
                input.value = next;
            }
            return;
        }
        const stepButton = event.target.closest('[data-quantity-step]');
        const removeButton = event.target.closest('[data-cart-remove]');
        if (!stepButton && !removeButton) return;
        const row = event.target.closest('[data-cart-item]');
        if (!row) return;
        event.preventDefault();
        const csrf = row.querySelector('[data-cart-csrf]');
        const csrfHeader = row.querySelector('[data-cart-csrf-header]');
        const toyCode = row.dataset.cartItem;
        try {
            let cart;
            if (removeButton) {
                cart = await request(`/api/gio-hang/items/${encodeURIComponent(toyCode)}`, 'DELETE',
                    csrf.value, csrfHeader.value);
            } else {
                const input = row.querySelector('[data-quantity-input]');
                const quantity = Math.min(99, Math.max(1,
                    Number(input.value) + Number(stepButton.dataset.quantityStep)));
                cart = await request(`/api/gio-hang/items/${encodeURIComponent(toyCode)}`, 'PUT',
                    csrf.value, csrfHeader.value, { quantity });
            }
            applyCart(cart);
        } catch (error) {
            showError(error.message);
        }
    });

    document.addEventListener('change', async (event) => {
        const input = event.target.closest('[data-quantity-input]');
        if (!input) return;
        const row = input.closest('[data-cart-item]');
        const csrf = row.querySelector('[data-cart-csrf]');
        const csrfHeader = row.querySelector('[data-cart-csrf-header]');
        try {
            const cart = await request(`/api/gio-hang/items/${encodeURIComponent(row.dataset.cartItem)}`, 'PUT',
                csrf.value, csrfHeader.value, { quantity: Number(input.value) });
            applyCart(cart);
        } catch (error) {
            showError(error.message);
        }
    });
})();
