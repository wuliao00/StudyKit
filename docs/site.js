(function () {
  'use strict';

  // 主题仅保存在当前浏览器，不发起请求，也不使用第三方脚本。
  var themeButton = document.querySelector('[data-theme-toggle]');
  function applyTheme(theme) {
    document.documentElement.dataset.theme = theme;
    if (themeButton) {
      themeButton.textContent = theme === 'dark' ? '切换浅色' : '切换深色';
      themeButton.setAttribute('aria-label', theme === 'dark' ? '切换到浅色模式' : '切换到深色模式');
    }
  }
  var storedTheme = null;
  try { storedTheme = localStorage.getItem('studykit-theme'); } catch (_) { /* 隐私模式下仍可用系统主题 */ }
  if (storedTheme === 'dark' || storedTheme === 'light') applyTheme(storedTheme);
  if (themeButton) {
    if (!storedTheme && window.matchMedia('(prefers-color-scheme: dark)').matches) applyTheme('dark');
    themeButton.addEventListener('click', function () {
      var current = document.documentElement.dataset.theme;
      if (!current) current = window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light';
      var next = current === 'dark' ? 'light' : 'dark';
      applyTheme(next);
      try { localStorage.setItem('studykit-theme', next); } catch (_) { /* 设置仍对本次阅读生效 */ }
    });
  }

  var progress = document.querySelector('[data-reading-progress]');
  if (progress) {
    var ticking = false;
    var updateProgress = function () {
      var distance = document.documentElement.scrollHeight - window.innerHeight;
      var percent = distance > 0 ? Math.min(100, Math.max(0, window.scrollY / distance * 100)) : 100;
      progress.style.width = percent + '%';
      progress.setAttribute('aria-valuenow', String(Math.round(percent)));
      ticking = false;
    };
    window.addEventListener('scroll', function () {
      if (!ticking) { window.requestAnimationFrame(updateProgress); ticking = true; }
    }, { passive: true });
    window.addEventListener('resize', updateProgress);
    updateProgress();
  }

  document.querySelectorAll('[data-print]').forEach(function (button) {
    button.addEventListener('click', function () { window.print(); });
  });

  var headings = document.querySelectorAll('main h2');
  var toc = document.querySelector('[data-toc-list]');
  if (toc && headings.length) {
    headings.forEach(function (heading, index) {
      if (!heading.id) heading.id = 'section-' + (index + 1);
      var item = document.createElement('li');
      var link = document.createElement('a');
      link.href = '#' + heading.id;
      link.textContent = heading.textContent;
      item.appendChild(link);
      toc.appendChild(item);
    });
  }
}());
