document.addEventListener('submit', async (event) => {
    const form = event.target.closest('[data-flash-reserve]');
    if (!form) return;
    event.preventDefault();
    const message = form.querySelector('[aria-live="polite"]');
    const button = form.querySelector('button');
    button.disabled = true;
    message.textContent = 'Đang giữ suất...';
    try {
        const response = await fetch(form.action, {
            method: 'POST',
            headers: {'X-CSRF-TOKEN': form.querySelector('input[name="_csrf"]').value}
        });
        const result = await response.json();
        if (!response.ok) throw new Error(result.message || 'Không thể giữ suất.');
        message.textContent = `Đã thêm vào giỏ với giá ưu đãi · còn ${result.remaining} suất`;
    } catch (error) {
        message.textContent = error.message;
        button.disabled = false;
    }
});
