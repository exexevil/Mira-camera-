(() => {
  const year = document.getElementById("current-year");
  if (year) year.textContent = String(new Date().getFullYear());
  const toggle = document.querySelector(".menu-toggle");
  const nav = document.getElementById("nav");
  if (toggle && nav) {
    const close = () => { toggle.setAttribute("aria-expanded","false"); toggle.setAttribute("aria-label","Open menu"); nav.classList.remove("is-open"); };
    toggle.addEventListener("click", () => {
      const open = toggle.getAttribute("aria-expanded") === "true";
      toggle.setAttribute("aria-expanded",String(!open));
      toggle.setAttribute("aria-label",open ? "Open menu" : "Close menu");
      nav.classList.toggle("is-open",!open);
    });
    nav.querySelectorAll("a").forEach(a => a.addEventListener("click",close));
    document.addEventListener("keydown",e => { if(e.key === "Escape") close(); });
    document.addEventListener("click",e => { if(!nav.contains(e.target) && !toggle.contains(e.target)) close(); });
  }
  const items = document.querySelectorAll(".reveal");
  if ("IntersectionObserver" in window) {
    const observer = new IntersectionObserver((entries,obs) => entries.forEach(entry => {
      if(entry.isIntersecting){entry.target.classList.add("is-visible");obs.unobserve(entry.target);}
    }),{threshold:.12,rootMargin:"0px 0px -28px 0px"});
    items.forEach(item => observer.observe(item));
  } else items.forEach(item => item.classList.add("is-visible"));
})();