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
        copyText(text).then(function () {
            button.textContent = '已复制';
            window.setTimeout(function () {
                button.textContent = '复制';
            }, 1500);
        }).catch(function () {
            button.textContent = '复制失败';
            window.setTimeout(function () {
                button.textContent = '复制';
            }, 1500);
        });
    });
})();
