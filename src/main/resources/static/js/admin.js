(function () {
    'use strict';

    var sidebar = document.getElementById('adminSidebar');
    var toggle = document.querySelector('.admin-menu-toggle');
    var closeButton = sidebar ? sidebar.querySelector('.admin-sidebar-close') : null;
    var overlay = document.querySelector('[data-admin-overlay]');
    if (!sidebar || !toggle) {
        return;
    }

    function setOpen(open) {
        sidebar.classList.toggle('is-open', open);
        document.body.classList.toggle('admin-nav-open', open);
        toggle.setAttribute('aria-expanded', open ? 'true' : 'false');
        if (overlay) {
            overlay.hidden = !open;
            overlay.classList.toggle('is-open', open);
        }
        if (open && closeButton) {
            closeButton.focus();
        }
    }

    toggle.addEventListener('click', function () {
        setOpen(!sidebar.classList.contains('is-open'));
    });

    if (closeButton) {
        closeButton.addEventListener('click', function () {
            setOpen(false);
            toggle.focus();
        });
    }

    if (overlay) {
        overlay.addEventListener('click', function () {
            setOpen(false);
            toggle.focus();
        });
    }

    document.addEventListener('keydown', function (event) {
        if (event.key === 'Escape' && sidebar.classList.contains('is-open')) {
            setOpen(false);
            toggle.focus();
        }
        if (event.key === 'Tab' && sidebar.classList.contains('is-open')) {
            var focusables = Array.prototype.slice.call(
                sidebar.querySelectorAll('a[href], button:not([disabled])')
            ).filter(function (el) {
                return el.getClientRects().length > 0 && el.offsetParent !== null;
            });
            if (!focusables.length) {
                return;
            }
            var first = focusables[0];
            var last = focusables[focusables.length - 1];
            if (event.shiftKey && document.activeElement === first) {
                event.preventDefault();
                last.focus();
            } else if (!event.shiftKey && document.activeElement === last) {
                event.preventDefault();
                first.focus();
            }
        }
    });

    sidebar.addEventListener('click', function (event) {
        if (window.innerWidth <= 900 && event.target.closest('a')) {
            setOpen(false);
        }
    });

    window.addEventListener('resize', function () {
        if (window.innerWidth > 900 && sidebar.classList.contains('is-open')) {
            setOpen(false);
        }
    });
})();

(function () {
    'use strict';

    document.querySelectorAll('.select-all').forEach(function (master) {
        var formId = master.getAttribute('data-select-all');
        if (!formId) return;
        var selector = 'input[type="checkbox"][form="' + formId + '"]';
        function boxes() {
            return Array.prototype.slice.call(document.querySelectorAll(selector))
                .filter(function (box) { return !box.disabled; });
        }
        function sync() {
            var list = boxes();
            var checked = list.filter(function (box) { return box.checked; }).length;
            master.checked = list.length > 0 && checked === list.length;
            master.indeterminate = checked > 0 && checked < list.length;
        }
        master.addEventListener('change', function () {
            boxes().forEach(function (box) { box.checked = master.checked; });
            sync();
        });
        document.addEventListener('change', function (event) {
            if (event.target && event.target.matches && event.target.matches(selector)) {
                sync();
            }
        });
        sync();
    });
})();

(function () {
    'use strict';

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
            ok ? resolve() : reject(new Error('copy failed'));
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
        var button = event.target.closest ? event.target.closest('.copy-media-btn') : null;
        if (!button) {
            return;
        }
        var url = button.getAttribute('data-copy-media-url') || '';
        copyText(url).then(function () {
            button.textContent = '已复制';
            window.setTimeout(function () {
                button.textContent = '复制地址';
            }, 1500);
        }).catch(function () {
            button.textContent = '复制失败';
            window.setTimeout(function () {
                button.textContent = '复制地址';
            }, 1500);
        });
    });
})();
