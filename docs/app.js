(() => {
  // Interactive Filter Studio Simulation
  const filterStageImg = document.getElementById("filterStageImg");
  const filterHudName = document.getElementById("filterHudName");
  const filterHudCategory = document.getElementById("filterHudCategory");
  const presetButtons = Array.from(document.querySelectorAll(".preset-btn"));
  const sceneButtons = Array.from(document.querySelectorAll(".scene-btn"));

  const filterProfiles = {
    natural: "none",
    amber: "contrast(1.08) saturate(1.16) sepia(0.18) brightness(0.98)",
    nordic: "contrast(1.05) saturate(0.84) hue-rotate(8deg) brightness(1.02)",
    noir: "grayscale(1) contrast(1.24) brightness(0.96)",
    kodak: "contrast(1.1) saturate(1.22) sepia(0.14) hue-rotate(-6deg)",
    cinematic: "contrast(1.14) saturate(1.08) hue-rotate(12deg) brightness(0.95)"
  };

  presetButtons.forEach((btn) => {
    btn.addEventListener("click", () => {
      const key = btn.dataset.preset || "natural";
      presetButtons.forEach((b) => b.setAttribute("aria-pressed", String(b === btn)));
      if (filterStageImg) {
        filterStageImg.style.filter = filterProfiles[key] || "none";
      }
      if (filterHudName) {
        filterHudName.textContent = btn.dataset.label || "Natural Pure";
      }
      if (filterHudCategory) {
        filterHudCategory.textContent = `${btn.dataset.category || "Natural"} • Web Filter Preview`;
      }
    });
  });

  sceneButtons.forEach((btn) => {
    btn.addEventListener("click", () => {
      sceneButtons.forEach((b) => b.setAttribute("aria-pressed", String(b === btn)));
      if (filterStageImg && btn.dataset.src) {
        filterStageImg.src = btn.dataset.src;
        filterStageImg.alt = btn.dataset.alt || "Illustrative scenic photograph for filter preview";
      }
    });
  });

  // Gallery Category Filter
  const categoryButtons = Array.from(document.querySelectorAll(".gallery-filter-btn"));
  const photoCards = Array.from(document.querySelectorAll(".photo-card"));

  categoryButtons.forEach((btn) => {
    btn.addEventListener("click", () => {
      const cat = btn.dataset.category || "all";
      categoryButtons.forEach((b) => {
        const active = b === btn;
        b.classList.toggle("is-active", active);
        b.setAttribute("aria-pressed", String(active));
      });
      photoCards.forEach((card) => {
        const match = cat === "all" || card.dataset.category === cat;
        card.classList.toggle("is-hidden", !match);
      });
    });
  });

  // Accessible Lightbox Modal
  const lightbox = document.getElementById("lightbox");
  const lightboxImg = document.getElementById("lightboxImg");
  const lightboxTitle = document.getElementById("lightboxTitle");
  const lightboxMeta = document.getElementById("lightboxMeta");
  const lightboxClose = document.getElementById("lightboxClose");
  const lightboxPrev = document.getElementById("lightboxPrev");
  const lightboxNext = document.getElementById("lightboxNext");
  let activeIndex = 0;

  function visibleCards() {
    return photoCards.filter((card) => !card.classList.contains("is-hidden"));
  }

  function renderLightbox(index) {
    const cards = visibleCards();
    if (!cards.length || !lightboxImg) return;
    activeIndex = (index + cards.length) % cards.length;
    const card = cards[activeIndex];
    const img = card.querySelector("img");
    if (!img) return;
    lightboxImg.src = img.src;
    lightboxImg.alt = img.alt;
    if (lightboxTitle) {
      lightboxTitle.textContent = card.dataset.title || "Illustrative Photography";
    }
    if (lightboxMeta) {
      lightboxMeta.textContent = card.dataset.meta || "Illustrative AI visual";
    }
  }

  function openLightbox(card) {
    const cards = visibleCards();
    const idx = Math.max(0, cards.indexOf(card));
    renderLightbox(idx);
    if (lightbox) {
      lightbox.classList.add("is-open");
      lightbox.setAttribute("aria-hidden", "false");
      document.body.style.overflow = "hidden";
      lightboxClose?.focus();
    }
  }

  function closeLightbox() {
    if (!lightbox) return;
    lightbox.classList.remove("is-open");
    lightbox.setAttribute("aria-hidden", "true");
    document.body.style.overflow = "";
  }

  photoCards.forEach((card) => {
    card.addEventListener("click", () => openLightbox(card));
    card.addEventListener("keydown", (e) => {
      if (e.key === "Enter" || e.key === " ") {
        e.preventDefault();
        openLightbox(card);
      }
    });
  });

  lightboxClose?.addEventListener("click", closeLightbox);
  lightboxPrev?.addEventListener("click", () => renderLightbox(activeIndex - 1));
  lightboxNext?.addEventListener("click", () => renderLightbox(activeIndex + 1));

  lightbox?.addEventListener("click", (e) => {
    if (e.target === lightbox) closeLightbox();
  });

  document.addEventListener("keydown", (e) => {
    if (!lightbox?.classList.contains("is-open")) return;
    if (e.key === "Escape") closeLightbox();
    if (e.key === "ArrowLeft") renderLightbox(activeIndex - 1);
    if (e.key === "ArrowRight") renderLightbox(activeIndex + 1);
  });
})();
