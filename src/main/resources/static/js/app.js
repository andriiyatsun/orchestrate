(function () {
    'use strict';

    document.documentElement.classList.add('js');

    function closest(target, selector) {
        return target instanceof Element ? target.closest(selector) : null;
    }

    function initDismissibleAlerts() {
        document.querySelectorAll('[data-dismissible]').forEach(function (alert) {
            var button = document.createElement('button');
            button.type = 'button';
            button.className = 'alert-close';
            button.setAttribute('aria-label', 'Закрити');
            button.textContent = '×';
            alert.appendChild(button);
        });
    }

    document.addEventListener('click', function (event) {
        var toggle = closest(event.target, '[data-nav-toggle]');
        if (toggle) {
            var nav = document.getElementById(toggle.getAttribute('aria-controls'));
            if (nav) {
                var open = nav.classList.toggle('is-open');
                toggle.setAttribute('aria-expanded', String(open));
            }
            return;
        }

        var close = closest(event.target, '.alert-close');
        if (close) {
            close.parentElement.remove();
        }
    });

    document.addEventListener('DOMContentLoaded', function () {
        initDismissibleAlerts();
    });
})();
