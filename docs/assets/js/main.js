(function () {
  'use strict';

  const reduceMotion = window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches;

  // ---------- header scroll state
  const header = document.getElementById('siteHeader');
  const onScroll = () => {
    if (header) header.classList.toggle('scrolled', window.scrollY > 24);
  };
  window.addEventListener('scroll', onScroll, { passive: true });
  onScroll();

  // ---------- mobile nav
  const navToggle = document.getElementById('navToggle');
  const nav = document.getElementById('primaryNav');
  if (navToggle && nav) {
    const setNav = (open) => {
      nav.classList.toggle('open', open);
      navToggle.classList.toggle('open', open);
      navToggle.setAttribute('aria-expanded', open ? 'true' : 'false');
      navToggle.setAttribute('aria-label', open ? 'Close menu' : 'Open menu');
    };
    navToggle.addEventListener('click', () => setNav(!nav.classList.contains('open')));
    nav.querySelectorAll('a').forEach((a) => a.addEventListener('click', () => setNav(false)));
    document.addEventListener('click', (e) => {
      if (nav.classList.contains('open') && !nav.contains(e.target) && !navToggle.contains(e.target)) setNav(false);
    });
    document.addEventListener('keydown', (e) => {
      if (e.key === 'Escape' && nav.classList.contains('open')) setNav(false);
    });
  }

  // ---------- reveal on scroll
  const revealEls = Array.from(document.querySelectorAll('.reveal'));
  if ('IntersectionObserver' in window && !reduceMotion) {
    const io = new IntersectionObserver((entries) => {
      entries.forEach((entry) => {
        if (entry.isIntersecting) {
          entry.target.classList.add('visible');
          io.unobserve(entry.target);
        }
      });
    }, { threshold: 0.1, rootMargin: '0px 0px -40px 0px' });
    revealEls.forEach((el) => io.observe(el));
  } else {
    revealEls.forEach((el) => el.classList.add('visible'));
  }

  // ---------- hero starfield
  const canvas = document.getElementById('stars');
  if (canvas) {
    if (reduceMotion) {
      canvas.style.display = 'none';
    } else {
      const ctx = canvas.getContext('2d');
      let w = 0, h = 0, dpr = 1, stars = [], rafId = 0, running = true, lastT = 0;

      const resize = () => {
        const rect = canvas.parentElement.getBoundingClientRect();
        dpr = Math.min(window.devicePixelRatio || 1, 2);
        w = Math.max(1, rect.width);
        h = Math.max(1, rect.height);
        canvas.width = Math.round(w * dpr);
        canvas.height = Math.round(h * dpr);
        canvas.style.width = w + 'px';
        canvas.style.height = h + 'px';
        ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
        const count = Math.round(Math.min(170, Math.max(60, (w * h) / 11000)));
        stars = [];
        let seed = 1337;
        const rnd = () => {
          seed = (seed * 16807) % 2147483647;
          return (seed - 1) / 2147483646;
        };
        for (let i = 0; i < count; i++) {
          const layer = rnd();
          stars.push({
            x: rnd() * w,
            y: rnd() * h,
            r: layer < 0.75 ? 0.7 + rnd() * 0.9 : 1.3 + rnd() * 1.4,
            a: 0.25 + rnd() * 0.7,
            tw: 0.4 + rnd() * 1.8,
            ph: rnd() * Math.PI * 2,
            drift: (layer < 0.75 ? 2 : 5) * (0.4 + rnd() * 0.8),
            big: layer > 0.9
          });
        }
      };

      const draw = (t) => {
        ctx.clearRect(0, 0, w, h);
        const dt = Math.min(0.05, (t - lastT) / 1000 || 0.016);
        lastT = t;
        for (const s of stars) {
          s.y -= s.drift * dt;
          if (s.y < -4) { s.y = h + 4; }
          const twinkle = 0.65 + 0.35 * Math.sin(t * 0.0012 * s.tw + s.ph);
          const alpha = s.a * twinkle;
          ctx.beginPath();
          ctx.fillStyle = 'rgba(225, 228, 255, ' + alpha.toFixed(3) + ')';
          ctx.arc(s.x, s.y, s.r, 0, Math.PI * 2);
          ctx.fill();
          if (s.big) {
            ctx.beginPath();
            ctx.fillStyle = 'rgba(183, 164, 255, ' + (alpha * 0.22).toFixed(3) + ')';
            ctx.arc(s.x, s.y, s.r * 3.4, 0, Math.PI * 2);
            ctx.fill();
          }
        }
        if (running) rafId = requestAnimationFrame(draw);
      };

      resize();
      let resizeTimer = null;
      window.addEventListener('resize', () => {
        clearTimeout(resizeTimer);
        resizeTimer = setTimeout(resize, 120);
      });
      if ('IntersectionObserver' in window) {
        const io = new IntersectionObserver((entries) => {
          entries.forEach((entry) => {
            if (entry.isIntersecting && !running) {
              running = true;
              lastT = performance.now();
              rafId = requestAnimationFrame(draw);
            } else if (!entry.isIntersecting && running) {
              running = false;
              cancelAnimationFrame(rafId);
            }
          });
        }, { threshold: 0.02 });
        io.observe(canvas);
      }
      rafId = requestAnimationFrame(draw);
    }
  }

  // ---------- gallery filters
  const filterButtons = Array.from(document.querySelectorAll('.filter-btn'));
  const galleryItems = Array.from(document.querySelectorAll('.gallery-item'));
  let currentFilter = 'all';
  const applyFilter = (filter) => {
    currentFilter = filter;
    filterButtons.forEach((b) => {
      const active = b.dataset.filter === filter;
      b.classList.toggle('active', active);
      b.setAttribute('aria-selected', active ? 'true' : 'false');
    });
    galleryItems.forEach((item) => {
      const show = filter === 'all' || item.dataset.cat === filter;
      item.classList.toggle('hidden', !show);
      if (show) {
        item.classList.remove('filtering');
        void item.offsetWidth;
        item.classList.add('filtering');
        item.classList.add('visible');
      }
    });
  };
  filterButtons.forEach((btn) => btn.addEventListener('click', () => applyFilter(btn.dataset.filter)));

  // ---------- lightbox
  const lightbox = document.getElementById('lightbox');
  const lbImage = document.getElementById('lbImage');
  const lbCaption = document.getElementById('lbCaption');
  const lbClose = document.getElementById('lbClose');
  const lbPrev = document.getElementById('lbPrev');
  const lbNext = document.getElementById('lbNext');
  let lbIndex = 0;
  let lbItems = [];

  const visibleItems = () => galleryItems.filter((el) => !el.classList.contains('hidden'));

  const renderLightbox = () => {
    const item = lbItems[lbIndex];
    if (!item) return;
    lbImage.src = item.dataset.src || item.querySelector('img').src;
    lbImage.alt = item.querySelector('img').alt || item.dataset.title || '';
    lbCaption.textContent = item.dataset.title || '';
  };

  const openLightbox = (item) => {
    lbItems = visibleItems();
    lbIndex = Math.max(0, lbItems.indexOf(item));
    renderLightbox();
    lightbox.hidden = false;
    document.body.style.overflow = 'hidden';
    lbClose.focus({ preventScroll: true });
  };

  const closeLightbox = () => {
    lightbox.hidden = true;
    document.body.style.overflow = '';
    lbImage.src = '';
  };

  const stepLightbox = (dir) => {
    if (!lbItems.length) return;
    lbIndex = (lbIndex + dir + lbItems.length) % lbItems.length;
    renderLightbox();
  };

  galleryItems.forEach((item) => {
    item.addEventListener('click', () => openLightbox(item));
  });
  lbClose.addEventListener('click', closeLightbox);
  lbPrev.addEventListener('click', () => stepLightbox(-1));
  lbNext.addEventListener('click', () => stepLightbox(1));
  lightbox.addEventListener('click', (e) => {
    if (e.target === lightbox) closeLightbox();
  });
  document.addEventListener('keydown', (e) => {
    if (lightbox.hidden) return;
    if (e.key === 'Escape') closeLightbox();
    else if (e.key === 'ArrowLeft') stepLightbox(-1);
    else if (e.key === 'ArrowRight') stepLightbox(1);
  });

  // ---------- FAQ accordion (close siblings)
  const faqDetails = Array.from(document.querySelectorAll('.faq-list details'));
  faqDetails.forEach((d) => {
    d.addEventListener('toggle', () => {
      if (d.open) {
        faqDetails.forEach((other) => {
          if (other !== d && other.open) other.open = false;
        });
      }
    });
  });

  // ---------- year
  const yearEl = document.getElementById('year');
  if (yearEl) yearEl.textContent = String(new Date().getFullYear());
})();
