(() => {
  const REPO = "exexevil/Mira-camera-";
  const FALLBACK_APK_URL = `https://github.com/${REPO}/releases/latest/download/MIRA-Camera-latest.apk`;
  const RELEASES_API = `https://api.github.com/repos/${REPO}/releases/latest`;

  // Live copyright year
  const yearEl = document.getElementById("current-year");
  if (yearEl) yearEl.textContent = String(new Date().getFullYear());

  // =========================================================================
  // 1. Direct One-Tap GitHub Release APK Integration
  // =========================================================================
  const downloadLinks = Array.from(document.querySelectorAll("[data-apk-download]"));
  const versionBadges = Array.from(document.querySelectorAll("[data-release-version], [data-release-version-short], [data-release-meta-version]"));
  const sizeBadges = Array.from(document.querySelectorAll("[data-release-size], [data-release-meta-size]"));
  const metaFileEl = document.querySelector("[data-release-meta-file]");
  const releaseNoteEl = document.querySelector("[data-release-note]");

  function formatBytes(bytes) {
    if (!Number.isFinite(bytes) || bytes <= 0) return "";
    const mb = bytes / (1024 * 1024);
    return mb >= 100 ? `${mb.toFixed(0)} MB` : `${mb.toFixed(1)} MB`;
  }

  function bindDownloadFeedback(anchor) {
    anchor.addEventListener("click", () => {
      anchor.classList.add("is-downloading");
      const labelEl = anchor.querySelector("[data-download-label]");
      const prev = labelEl ? labelEl.textContent : "";
      if (labelEl) labelEl.textContent = "Starting download…";
      setTimeout(() => {
        anchor.classList.remove("is-downloading");
        if (labelEl && prev) labelEl.textContent = prev;
      }, 2600);
    });
  }

  downloadLinks.forEach((a) => {
    a.href = FALLBACK_APK_URL;
    bindDownloadFeedback(a);
  });

  // Resolve latest real release APK automatically (updates URL, version, size)
  if ("fetch" in window) {
    fetch(RELEASES_API, { headers: { Accept: "application/vnd.github+json" } })
      .then((res) => (res.ok ? res.json() : null))
      .then((release) => {
        if (!release || !Array.isArray(release.assets)) return;
        const apkAsset =
          release.assets.find((a) => a.name === "MIRA-Camera-latest.apk") ||
          release.assets.find((a) => typeof a.name === "string" && a.name.toLowerCase().endsWith(".apk"));

        if (!apkAsset || typeof apkAsset.browser_download_url !== "string") return;
        if (!apkAsset.browser_download_url.startsWith("https://github.com/")) return;

        const tag = typeof release.tag_name === "string" ? release.tag_name : "v1.3.0";
        const sizeLabel = formatBytes(apkAsset.size);

        downloadLinks.forEach((a) => {
          a.href = apkAsset.browser_download_url;
          a.setAttribute("download", apkAsset.name);
        });
        versionBadges.forEach((el) => {
          el.textContent = tag;
        });
        if (sizeLabel) {
          sizeBadges.forEach((el) => {
            el.textContent = sizeLabel;
          });
        }
        if (metaFileEl) metaFileEl.textContent = apkAsset.name;
        if (releaseNoteEl) {
          releaseNoteEl.textContent = sizeLabel
            ? `${tag} ready (${sizeLabel}) • Instant direct download • Android 7.0+`
            : `${tag} ready • Instant direct download • Android 7.0+`;
        }
      })
      .catch(() => {
        // Static direct GitHub Releases URL remains active as fallback
      });
  }

  // =========================================================================
  // 2. Sticky Header & Film-Advance Scroll Progress Bar
  // =========================================================================
  const header = document.getElementById("siteHeader");
  const progress = document.getElementById("scrollProgress");
  let ticking = false;

  function onScroll() {
    if (ticking) return;
    ticking = true;
    requestAnimationFrame(() => {
      const y = window.scrollY || 0;
      header?.classList.toggle("is-scrolled", y > 24);
      if (progress) {
        const max = Math.max(1, document.documentElement.scrollHeight - window.innerHeight);
        progress.style.width = `${Math.min(100, (y / max) * 100)}%`;
      }
      ticking = false;
    });
  }

  window.addEventListener("scroll", onScroll, { passive: true });
  onScroll();

  // =========================================================================
  // 3. Mobile Navigation Drawer
  // =========================================================================
  const menuToggle = document.querySelector(".menu-toggle");
  const primaryNav = document.getElementById("primary-nav");

  if (menuToggle && primaryNav) {
    const closeMenu = () => {
      menuToggle.setAttribute("aria-expanded", "false");
      menuToggle.setAttribute("aria-label", "Open navigation");
      primaryNav.classList.remove("is-open");
    };
    menuToggle.addEventListener("click", () => {
      const open = menuToggle.getAttribute("aria-expanded") === "true";
      menuToggle.setAttribute("aria-expanded", String(!open));
      menuToggle.setAttribute("aria-label", open ? "Open navigation" : "Close navigation");
      primaryNav.classList.toggle("is-open", !open);
    });
    primaryNav.querySelectorAll("a").forEach((link) => link.addEventListener("click", closeMenu));
    document.addEventListener("keydown", (e) => {
      if (e.key === "Escape") closeMenu();
    });
    document.addEventListener("click", (e) => {
      if (!primaryNav.contains(e.target) && !menuToggle.contains(e.target)) closeMenu();
    });
  }

  // =========================================================================
  // 4. Interactive Hero Handset Switcher & Subtle 3D Tilt
  // =========================================================================
  const heroDevice = document.getElementById("heroDevice");
  const heroDeviceImg = document.getElementById("heroDeviceImg");
  const heroDeviceBadge = document.getElementById("heroDeviceBadge");
  const heroModeBtns = Array.from(document.querySelectorAll(".hero-mode-btn"));

  heroModeBtns.forEach((btn) => {
    btn.addEventListener("click", () => {
      const src = btn.dataset.screen;
      if (!src || !heroDeviceImg) return;
      heroModeBtns.forEach((b) => b.setAttribute("aria-pressed", String(b === btn)));
      heroDeviceImg.style.opacity = "0.25";
      setTimeout(() => {
        heroDeviceImg.src = src;
        heroDeviceImg.alt = btn.dataset.alt || "Genuine MIRA Camera interface screenshot";
        if (heroDeviceBadge) heroDeviceBadge.textContent = btn.dataset.badge || "";
        heroDeviceImg.style.opacity = "1";
      }, 110);
    });
  });

  const prefersReducedMotion = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
  const finePointer = window.matchMedia("(pointer: fine) and (hover: hover)").matches;

  if (heroDevice && finePointer && !prefersReducedMotion) {
    heroDevice.addEventListener("mousemove", (e) => {
      const rect = heroDevice.getBoundingClientRect();
      const px = (e.clientX - rect.left) / rect.width - 0.5;
      const py = (e.clientY - rect.top) / rect.height - 0.5;
      heroDevice.style.transform = `rotateY(${(px * 9).toFixed(2)}deg) rotateX(${(-py * 7).toFixed(2)}deg)`;
    });
    heroDevice.addEventListener("mouseleave", () => {
      heroDevice.style.transform = "";
    });
  }

  // =========================================================================
  // 5. Interactive Color Darkroom (Split Compare Slider)
  // =========================================================================
  const compareSlider = document.getElementById("compareSlider");
  const compareAfterWrap = document.getElementById("compareAfterWrap");
  const compareLine = document.getElementById("compareLine");
  const compareKnob = document.getElementById("compareKnob");
  const compareBeforeImg = document.getElementById("compareBeforeImg");
  const compareAfterImg = document.getElementById("compareAfterImg");
  const compareGradeLabel = document.getElementById("compareGradeLabel");
  const presetBtns = Array.from(document.querySelectorAll(".preset-btn"));
  const sceneBtns = Array.from(document.querySelectorAll(".darkroom-scene-btn"));

  const gradeFilters = {
    amber: "contrast(1.1) saturate(1.18) sepia(0.22) brightness(0.97)",
    noir: "grayscale(1) contrast(1.3) brightness(0.96)",
    cobalt: "contrast(1.08) saturate(0.92) hue-rotate(16deg) brightness(0.94)",
    film: "contrast(1.06) saturate(1.2) sepia(0.14) hue-rotate(-8deg) brightness(1.02)",
    nordic: "contrast(1.04) saturate(0.74) brightness(1.03)",
    emerald: "contrast(1.07) saturate(1.06) hue-rotate(-14deg) brightness(0.95)"
  };

  function updateSplit(pct) {
    const val = Math.max(0, Math.min(100, Number(pct)));
    if (compareAfterWrap) compareAfterWrap.style.clipPath = `inset(0 0 0 ${val}%)`;
    if (compareLine) compareLine.style.left = `${val}%`;
    if (compareKnob) compareKnob.style.left = `${val}%`;
  }

  if (compareSlider) {
    compareSlider.addEventListener("input", () => updateSplit(compareSlider.value));
    updateSplit(compareSlider.value);
  }

  if (compareAfterImg) {
    compareAfterImg.style.filter = gradeFilters.amber;
  }

  presetBtns.forEach((btn) => {
    btn.addEventListener("click", () => {
      const key = btn.dataset.preset || "amber";
      presetBtns.forEach((b) => b.setAttribute("aria-pressed", String(b === btn)));
      if (compareAfterImg) compareAfterImg.style.filter = gradeFilters[key] || "none";
      if (compareGradeLabel) compareGradeLabel.textContent = btn.dataset.label || "Grade";
    });
  });

  sceneBtns.forEach((btn) => {
    btn.addEventListener("click", () => {
      const src = btn.dataset.src;
      if (!src) return;
      sceneBtns.forEach((b) => b.setAttribute("aria-pressed", String(b === btn)));
      if (compareBeforeImg) {
        compareBeforeImg.src = src;
        compareBeforeImg.alt = btn.dataset.alt || "Original ungraded photograph";
      }
      if (compareAfterImg) {
        compareAfterImg.src = src;
        compareAfterImg.alt = btn.dataset.alt || "Color-graded preview photograph";
      }
    });
  });

  // =========================================================================
  // 6. Exhibition Gallery Filtering
  // =========================================================================
  const exFilterBtns = Array.from(document.querySelectorAll(".ex-filter-btn"));
  const exTiles = Array.from(document.querySelectorAll(".ex-tile"));

  exFilterBtns.forEach((btn) => {
    btn.addEventListener("click", () => {
      const cat = btn.dataset.cat || "all";
      exFilterBtns.forEach((b) => {
        const active = b === btn;
        b.classList.toggle("is-active", active);
        b.setAttribute("aria-pressed", String(active));
      });
      exTiles.forEach((tile) => {
        const show = cat === "all" || tile.dataset.cat === cat;
        tile.classList.toggle("is-hidden", !show);
      });
    });
  });

  // =========================================================================
  // 7. Full-Screen Blackout Lightbox (App Screens & Exhibition)
  // =========================================================================
  const lightbox = document.getElementById("lightbox");
  const lightboxImg = document.getElementById("lightboxImg");
  const lightboxTitle = document.getElementById("lightboxTitle");
  const lightboxKicker = document.getElementById("lightboxKicker");
  const lightboxPrev = document.getElementById("lightboxPrev");
  const lightboxNext = document.getElementById("lightboxNext");
  const lightboxClose = document.getElementById("lightboxClose");

  const lbTriggers = Array.from(document.querySelectorAll("[data-lightbox-group]"));
  let activeGroup = "exhibition";
  let activeIdx = 0;

  function currentGroupItems() {
    return lbTriggers.filter(
      (el) => el.dataset.lightboxGroup === activeGroup && !el.classList.contains("is-hidden")
    );
  }

  function renderLightbox(index) {
    const items = currentGroupItems();
    if (!items.length || !lightboxImg) return;
    activeIdx = (index + items.length) % items.length;
    const item = items[activeIdx];
    const img = item.querySelector("img");
    if (!img) return;
    lightboxImg.src = img.currentSrc || img.src;
    lightboxImg.alt = img.alt;
    if (lightboxTitle) lightboxTitle.textContent = item.dataset.title || "";
    if (lightboxKicker) lightboxKicker.textContent = item.dataset.kicker || "";
  }

  function openLightbox(trigger) {
    activeGroup = trigger.dataset.lightboxGroup || "exhibition";
    const items = currentGroupItems();
    renderLightbox(Math.max(0, items.indexOf(trigger)));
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

  lbTriggers.forEach((el) => {
    el.addEventListener("click", () => openLightbox(el));
    el.addEventListener("keydown", (e) => {
      if (e.key === "Enter" || e.key === " ") {
        e.preventDefault();
        openLightbox(el);
      }
    });
  });

  lightboxPrev?.addEventListener("click", () => renderLightbox(activeIdx - 1));
  lightboxNext?.addEventListener("click", () => renderLightbox(activeIdx + 1));
  lightboxClose?.addEventListener("click", closeLightbox);
  lightbox?.addEventListener("click", (e) => {
    if (e.target === lightbox) closeLightbox();
  });
  document.addEventListener("keydown", (e) => {
    if (!lightbox?.classList.contains("is-open")) return;
    if (e.key === "Escape") closeLightbox();
    if (e.key === "ArrowLeft") renderLightbox(activeIdx - 1);
    if (e.key === "ArrowRight") renderLightbox(activeIdx + 1);
  });

  // =========================================================================
  // 8. Subtle Viewfinder Cursor Ring (Desktop Only)
  // =========================================================================
  const cursorRing = document.getElementById("cursorRing");
  if (cursorRing && finePointer && !prefersReducedMotion) {
    let cx = -100;
    let cy = -100;
    let tx = -100;
    let ty = -100;

    document.addEventListener("mousemove", (e) => {
      tx = e.clientX;
      ty = e.clientY;
      cursorRing.classList.add("is-active");
    }, { passive: true });

    document.addEventListener("mouseleave", () => {
      cursorRing.classList.remove("is-active");
    });

    const hoverTargets = "a, button, summary, input, .screen-card, .ex-tile";
    document.addEventListener("mouseover", (e) => {
      cursorRing.classList.toggle("is-hover", Boolean(e.target.closest?.(hoverTargets)));
    }, { passive: true });

    function tickCursor() {
      cx += (tx - cx) * 0.22;
      cy += (ty - cy) * 0.22;
      cursorRing.style.left = `${cx}px`;
      cursorRing.style.top = `${cy}px`;
      requestAnimationFrame(tickCursor);
    }
    requestAnimationFrame(tickCursor);
  }

  // =========================================================================
  // 9. Staggered Scroll Reveals
  // =========================================================================
  const revealItems = document.querySelectorAll(".reveal");
  if ("IntersectionObserver" in window && !prefersReducedMotion) {
    const observer = new IntersectionObserver(
      (entries, current) => {
        entries.forEach((entry) => {
          if (entry.isIntersecting) {
            entry.target.classList.add("is-visible");
            current.unobserve(entry.target);
          }
        });
      },
      { threshold: 0.1, rootMargin: "0px 0px -32px 0px" }
    );
    revealItems.forEach((el) => observer.observe(el));
  } else {
    revealItems.forEach((el) => el.classList.add("is-visible"));
  }
})();