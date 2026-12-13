// SwiftHome site: small motion layer (no libraries).
(() => {
  const reduce = matchMedia("(prefers-reduced-motion: reduce)").matches;

  // Headline: wrap each word so it can rise in on its own delay.
  document.querySelectorAll("[data-words]").forEach((el) => {
    let i = 0;
    el.innerHTML = el.innerHTML
      .split(/(<br>)/)
      .map((part) =>
        part === "<br>"
          ? part
          : part
              .split(" ")
              .filter(Boolean)
              .map((w) => `<span class="w" style="animation-delay:${0.15 + i++ * 0.09}s">${w}</span>`)
              .join(" "),
      )
      .join("");
  });

  // Scroll reveal, staggered within each group.
  const io = new IntersectionObserver(
    (entries) =>
      entries.forEach((e) => {
        if (!e.isIntersecting) return;
        e.target.classList.add("in");
        io.unobserve(e.target);
      }),
    { threshold: 0.15 },
  );
  document.querySelectorAll("[data-reveal]").forEach((el) => {
    const group = [...el.parentElement.children].filter((c) => c.hasAttribute("data-reveal"));
    el.style.setProperty("--d", group.indexOf(el) * 0.08 + "s");
    io.observe(el);
  });

  // Cursor spotlight on cards.
  document.querySelectorAll(".card").forEach((c) =>
    c.addEventListener("pointermove", (ev) => {
      const r = c.getBoundingClientRect();
      c.style.setProperty("--mx", ev.clientX - r.left + "px");
      c.style.setProperty("--my", ev.clientY - r.top + "px");
    }),
  );

  // Counters that tick up when visible.
  const cio = new IntersectionObserver(
    (entries) =>
      entries.forEach((e) => {
        if (!e.isIntersecting) return;
        const el = e.target;
        const to = +el.dataset.count;
        const suffix = el.dataset.suffix || "";
        const t0 = performance.now();
        const tick = (now) => {
          const p = Math.min(1, (now - t0) / 1400);
          el.textContent = Math.round(to * (1 - Math.pow(1 - p, 3))) + suffix;
          if (p < 1) requestAnimationFrame(tick);
        };
        requestAnimationFrame(tick);
        cio.unobserve(el);
      }),
    { threshold: 0.6 },
  );
  document.querySelectorAll("[data-count]").forEach((el) => cio.observe(el));

  // TV mockup: slideshow + 3D tilt that follows the pointer.
  const tv = document.getElementById("tv");
  if (!tv) return;
  const imgs = [...document.querySelectorAll("#screen img")];
  const dots = document.getElementById("dots");
  const cap = document.getElementById("cap");
  let cur = 0;
  let timer;
  const show = (n) => {
    imgs[cur].classList.remove("on");
    dots.children[cur].classList.remove("on");
    cur = (n + imgs.length) % imgs.length;
    imgs[cur].classList.add("on");
    dots.children[cur].classList.add("on");
    cap.textContent = imgs[cur].dataset.cap;
  };
  const restart = () => {
    clearInterval(timer);
    if (!reduce) timer = setInterval(() => show(cur + 1), 4500);
  };
  imgs.forEach((_, i) => {
    const b = document.createElement("button");
    b.setAttribute("aria-label", "Captura " + (i + 1));
    if (!i) b.className = "on";
    b.onclick = () => {
      show(i);
      restart();
    };
    dots.appendChild(b);
  });
  restart();

  if (!reduce && matchMedia("(pointer: fine)").matches) {
    const stage = tv.parentElement;
    stage.addEventListener("pointermove", (ev) => {
      const r = stage.getBoundingClientRect();
      const x = (ev.clientX - r.left) / r.width - 0.5;
      const y = (ev.clientY - r.top) / r.height - 0.5;
      tv.style.transform = `rotateY(${x * 10}deg) rotateX(${-y * 8}deg)`;
    });
    stage.addEventListener("pointerleave", () => {
      tv.style.transform = "";
    });
  }
})();
