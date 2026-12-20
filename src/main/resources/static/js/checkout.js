(() => {
    const form = document.querySelector('.checkout-form');
    const input = document.querySelector('#voucherCode');
    const summary = document.querySelector('[data-checkout-summary]');
    const applyButton = document.querySelector('[data-voucher-apply]');
    const message = document.querySelector('[data-voucher-message]');
    if (!form || !input || !summary || !applyButton || !message) return;

    const subtotal = summary.querySelector('[data-checkout-subtotal]');
    const shipping = summary.querySelector('[data-checkout-shipping]');
    const total = summary.querySelector('[data-checkout-total]');
    const discountRow = summary.querySelector('[data-voucher-discount-row]');
    const discountValue = summary.querySelector('[data-voucher-discount]');
    const csrf = form.querySelector('input[name="_csrf"]');
    let base = {
        subtotal: Number(summary.dataset.baseSubtotal),
        shippingFee: Number(summary.dataset.baseShippingFee),
        total: Number(summary.dataset.baseTotal)
    };
    let timer;
    let requestId = 0;

    const formatCurrency = (amount) => `${new Intl.NumberFormat('vi-VN').format(amount)}đ`;
    const showMessage = (text, isError) => {
        message.textContent = text;
        message.hidden = !text;
        message.classList.toggle('field-error', isError);
        message.classList.toggle('notice-success', Boolean(text) && !isError);
    };
    const resetDiscount = () => {
        discountRow.hidden = true;
        discountValue.textContent = formatCurrency(0);
        total.textContent = formatCurrency(base.total);
    };
    const renderQuote = (quote) => {
        base = {
            subtotal: quote.subtotal,
            shippingFee: quote.shippingFee,
            total: quote.subtotal + quote.shippingFee
        };
        subtotal.textContent = formatCurrency(quote.subtotal);
        shipping.textContent = quote.shippingFee === 0
            ? 'Miễn phí'
            : formatCurrency(quote.shippingFee);
        discountValue.textContent = `−${formatCurrency(quote.discountAmount)}`;
        discountRow.hidden = false;
        total.textContent = formatCurrency(quote.totalAmount);
    };

    const applyVoucher = async () => {
        const code = input.value.trim();
        const currentRequestId = ++requestId;
        if (!code) {
            resetDiscount();
            showMessage('', false);
            return;
        }

        applyButton.disabled = true;
        showMessage('Đang kiểm tra voucher…', false);
        try {
            const response = await fetch('/api/thanh-toan/voucher-preview', {
                method: 'POST',
                credentials: 'same-origin',
                headers: {
                    'Accept': 'application/json',
                    'Content-Type': 'application/json',
                    'X-CSRF-TOKEN': csrf ? csrf.value : ''
                },
                body: JSON.stringify({ voucherCode: code })
            });
            const payload = await response.json();
            if (currentRequestId !== requestId) return;
            if (!response.ok) throw new Error(payload.message || 'Không thể áp dụng voucher.');
            renderQuote(payload);
            showMessage(`Đã áp dụng ${payload.voucherCode}, giảm ${formatCurrency(payload.discountAmount)}.`, false);
        } catch (error) {
            if (currentRequestId !== requestId) return;
            resetDiscount();
            showMessage(error.message || 'Không thể kiểm tra voucher. Vui lòng thử lại.', true);
        } finally {
            if (currentRequestId === requestId) applyButton.disabled = false;
        }
    };

    input.addEventListener('input', () => {
        clearTimeout(timer);
        requestId++;
        applyButton.disabled = false;
        resetDiscount();
        showMessage('', false);
        if (input.value.trim()) timer = setTimeout(applyVoucher, 450);
    });
    input.addEventListener('keydown', (event) => {
        if (event.key === 'Enter') {
            event.preventDefault();
            clearTimeout(timer);
            applyVoucher();
        }
    });
    applyButton.addEventListener('click', () => {
        clearTimeout(timer);
        applyVoucher();
    });
    if (input.value.trim()) applyVoucher();
})();
