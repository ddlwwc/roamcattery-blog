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
    });

    window.addEventListener('resize', function () {
        if (window.innerWidth > 900 && sidebar.classList.contains('is-open')) {
            setOpen(false);
        }
    });
})();
