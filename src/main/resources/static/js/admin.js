document.addEventListener('click', async (event) => {
    const uploadButton = event.target.closest('[data-image-upload-btn]');
    if (uploadButton) {
        const box = uploadButton.closest('[data-image-upload]');
        const fileInput = box ? box.querySelector('[data-image-file]') : null;
        const message = box ? box.querySelector('[aria-live="polite"]') : null;
        if (!box || !fileInput || !fileInput.files || fileInput.files.length === 0) {
            if (message) message.textContent = 'Vui lòng chọn tệp ảnh trước.';
            return;
        }
        const data = new FormData();
        data.append('file', fileInput.files[0]);
        const csrf = document.querySelector('input[name="_csrf"]');
        if (csrf) data.append('_csrf', csrf.value);
        if (message) message.textContent = 'Đang tải ảnh...';
        try {
            const response = await fetch(box.dataset.action, {
                method: 'POST',
                headers: csrf ? {'X-CSRF-TOKEN': csrf.value} : {},
                body: data
            });
            const result = await response.json();
            if (!response.ok) throw new Error(result.message || 'Không thể tải ảnh.');
            const target = document.querySelector('#imagePath');
            target.value = `${target.value.trim()}${target.value.trim() ? '\n' : ''}${result.url}`;
            if (message) message.textContent = 'Đã tải ảnh và thêm đường dẫn.';
            fileInput.value = '';
        } catch (error) {
            if (message) message.textContent = error.message;
        }
        return;
    }

    const addButton = event.target.closest('[data-add-inventory-row]');
    if (addButton) {
        const rows = document.querySelector('[data-inventory-items]');
        const template = document.querySelector('#inventory-row-template');
        const index = rows.querySelectorAll('tr').length;
        const html = template.innerHTML.replaceAll('INDEX', String(index));
        rows.insertAdjacentHTML('beforeend', html);
        return;
    }

    const removeButton = event.target.closest('[data-remove-inventory-row]');
    if (removeButton) {
        const rows = document.querySelector('[data-inventory-items]');
        if (rows.querySelectorAll('tr').length > 1) removeButton.closest('tr').remove();
    }
});
