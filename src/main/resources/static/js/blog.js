(function () {
    'use strict';

    if (document.querySelector('meta[name="preview-mode"]')) {
        var banner = document.createElement('div');
        banner.className = 'preview-banner';
        banner.setAttribute('role', 'status');
        banner.textContent = '草稿预览：仅管理员可见，不会改变文章发布状态';
        document.body.insertBefore(banner, document.body.firstChild);
    }

    var copyLive = document.createElement('span');
    copyLive.className = 'sr-only';
    copyLive.setAttribute('aria-live', 'polite');
    document.body.appendChild(copyLive);
    var copyTimers = new WeakMap();

    function fallbackCopy(text) {
        return new Promise(function (resolve, reject) {
            var area = document.createElement('textarea');
            area.value = text;
            area.setAttribute('readonly', '');
            area.style.position = 'fixed';
            area.style.top = '-1000px';
            area.style.opacity = '0';
            document.body.appendChild(area);
            area.select();
            var ok = false;
            try {
                ok = document.execCommand('copy');
            } catch (e) {
                ok = false;
            }
            document.body.removeChild(area);
            if (ok) {
                resolve();
            } else {
                reject(new Error('copy failed'));
            }
        });
    }

    function copyText(text) {
        if (navigator.clipboard && window.isSecureContext) {
            return navigator.clipboard.writeText(text).catch(function () {
                return fallbackCopy(text);
            });
        }
        return fallbackCopy(text);
    }

    document.addEventListener('click', function (event) {
        var button = event.target.closest ? event.target.closest('.copy-code-btn') : null;
        if (!button) {
            return;
        }
        var block = button.closest('.code-block');
        var code = block ? block.querySelector('code') : null;
        var text = code ? code.textContent : '';
        var previousTimer = copyTimers.get(button);
        if (previousTimer) {
            window.clearTimeout(previousTimer);
        }
        function resetLabel() {
            button.textContent = '复制';
            button.setAttribute('aria-label', '复制代码');
        }
        copyText(text).then(function () {
            button.textContent = '已复制';
            button.setAttribute('aria-label', '已复制代码');
            copyLive.textContent = '代码已复制';
            copyTimers.set(button, window.setTimeout(resetLabel, 1500));
        }).catch(function () {
            button.textContent = '复制失败';
            button.setAttribute('aria-label', '复制失败');
            copyLive.textContent = '复制失败，请手动复制';
            copyTimers.set(button, window.setTimeout(resetLabel, 1500));
        });
    });

    var tocLinks = Array.prototype.slice.call(document.querySelectorAll('.post-toc-nav a'));
    if (tocLinks.length) {
        var linkById = {};
        tocLinks.forEach(function (link) {
            var href = link.getAttribute('href') || '';
            if (href.charAt(0) !== '#') return;
            var id;
            try {
                id = decodeURIComponent(href.slice(1));
            } catch (e) {
                id = href.slice(1);
            }
            if (!linkById[id]) linkById[id] = [];
            linkById[id].push(link);
        });
        var headings = Object.keys(linkById)
            .map(function (id) { return document.getElementById(id); })
            .filter(Boolean);
        if (headings.length && 'IntersectionObserver' in window) {
            var setActive = function (id) {
                tocLinks.forEach(function (link) {
                    link.classList.remove('is-active');
                    link.removeAttribute('aria-current');
                });
                (linkById[id] || []).forEach(function (link) {
                    link.classList.add('is-active');
                    link.setAttribute('aria-current', 'location');
                });
            };
            var observer = new IntersectionObserver(function (entries) {
                var visible = entries
                    .filter(function (entry) { return entry.isIntersecting; })
                    .sort(function (a, b) { return a.boundingClientRect.top - b.boundingClientRect.top; });
                if (visible.length) {
                    setActive(visible[0].target.id);
                }
            }, { rootMargin: '-84px 0px -65% 0px', threshold: 0 });
            headings.forEach(function (heading) { observer.observe(heading); });
        }
    }
})();
