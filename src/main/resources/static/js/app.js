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

    function copyText(text) {
        if (navigator.clipboard && window.isSecureContext) {
            return navigator.clipboard.writeText(text);
        }
        var field = document.createElement('textarea');
        field.value = text;
        field.setAttribute('readonly', '');
        field.className = 'sr-only';
        document.body.appendChild(field);
        field.select();
        try {
            document.execCommand('copy');
        } finally {
            field.remove();
        }
        return Promise.resolve();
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
            return;
        }

        var copy = closest(event.target, '[data-copy]');
        if (copy) {
            copyText(copy.getAttribute('data-copy')).then(function () {
                var holder = copy.parentElement;
                holder.classList.add('is-copied');
                copy.setAttribute('title', 'Скопійовано');
                window.setTimeout(function () {
                    holder.classList.remove('is-copied');
                    copy.setAttribute('title', 'Скопіювати код');
                }, 1500);
            });
        }
    });

    document.addEventListener('submit', function (event) {
        var form = event.target;
        var message = form.getAttribute('data-confirm');
        if (message && !window.confirm(message)) {
            event.preventDefault();
            return;
        }
        var submit = event.submitter || form.querySelector('[type="submit"]');
        if (submit && !form.hasAttribute('data-allow-resubmit')) {
            window.setTimeout(function () {
                submit.disabled = true;
            }, 0);
        }
    });

    document.addEventListener('DOMContentLoaded', function () {
        initDismissibleAlerts();
    });
})();
