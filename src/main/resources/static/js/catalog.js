(() => {
    const carousel = document.querySelector("[data-carousel]");
    if (carousel) {
        const slides = Array.from(carousel.querySelectorAll("[data-hero-slide]"));
        let current = slides.findIndex((slide) => slide.classList.contains("is-active"));
        if (current < 0) current = 0;

        const showSlide = (next) => {
            current = (next + slides.length) % slides.length;
            slides.forEach((slide, index) => {
                const active = index === current;
                slide.hidden = !active;
                slide.classList.toggle("is-active", active);
                slide.setAttribute("aria-hidden", String(!active));
            });
        };

        carousel.querySelector("[data-hero-prev]")?.addEventListener("click", () => showSlide(current - 1));
        carousel.querySelector("[data-hero-next]")?.addEventListener("click", () => showSlide(current + 1));
        if (slides.length > 1 && !window.matchMedia("(prefers-reduced-motion: reduce)").matches) {
            window.setInterval(() => showSlide(current + 1), 6500);
        }
    }

    document.querySelectorAll(".thumbnail-row button[data-image-src]").forEach((button) => {
        button.addEventListener("click", () => {
            const mainImage = document.querySelector("#product-main-image");
            if (!mainImage) return;
            mainImage.src = button.dataset.imageSrc;
            document.querySelectorAll(".thumbnail-row button").forEach((thumbnail) => {
                thumbnail.setAttribute("aria-pressed", String(thumbnail === button));
            });
        });
    });

    const input = document.querySelector("#catalog-search");
    const suggestions = document.querySelector("#search-suggestions");
    if (!input || !suggestions) return;

    let timer;
    let activeRequest;

    const hide = () => {
        suggestions.hidden = true;
        suggestions.replaceChildren();
    };

    const formatPrice = (value) => {
        if (typeof value !== "number") return "";
        return `${new Intl.NumberFormat("vi-VN").format(value)}đ`;
    };

    const render = (items) => {
        suggestions.replaceChildren();
        if (!items.length) {
            const empty = document.createElement("div");
            empty.className = "suggestion-empty";
            empty.textContent = "Không tìm thấy sản phẩm phù hợp";
            suggestions.append(empty);
            suggestions.hidden = false;
            return;
        }

        items.forEach((item) => {
            const link = document.createElement("a");
            link.className = "suggestion-item";
            link.setAttribute("role", "option");
            link.href = `/san-pham/${encodeURIComponent(item.slug)}`;

            const name = document.createElement("span");
            name.className = "suggestion-name";
            name.textContent = item.name;
            link.append(name);

            const price = document.createElement("span");
            price.className = "suggestion-price";
            price.textContent = formatPrice(item.price);
            link.append(price);
            suggestions.append(link);
        });
        suggestions.hidden = false;
    };

    const renderFailure = () => {
        suggestions.replaceChildren();
        const message = document.createElement("div");
        message.className = "suggestion-empty";
        message.textContent = "Chưa tải được gợi ý. Nhấn Enter để tìm kiếm.";
        suggestions.append(message);
        suggestions.hidden = false;
    };

    input.addEventListener("input", () => {
        window.clearTimeout(timer);
        if (activeRequest) activeRequest.abort();
        const query = input.value.trim();
        if (query.length < 2) {
            hide();
            return;
        }

        timer = window.setTimeout(async () => {
            activeRequest = new AbortController();
            try {
                const response = await fetch(`/api/san-pham/goi-y?q=${encodeURIComponent(query)}`, {
                    headers: { Accept: "application/json" },
                    signal: activeRequest.signal
                });
                if (!response.ok) throw new Error(`Tìm gợi ý thất bại (${response.status})`);
                render(await response.json());
            } catch (error) {
                if (error.name !== "AbortError") renderFailure();
            }
        }, 180);
    });

    input.addEventListener("keydown", (event) => {
        if (event.key === "Escape") hide();
    });
    document.addEventListener("click", (event) => {
        if (!suggestions.contains(event.target) && event.target !== input) hide();
    });
})();
