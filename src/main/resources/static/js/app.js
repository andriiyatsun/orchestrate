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

        var fill = closest(event.target, '[data-fill]');
        if (fill) {
            var input = document.getElementById(fill.getAttribute('data-fill'));
            if (input) {
                input.value = fill.getAttribute('data-value');
                input.dispatchEvent(new Event('input', {bubbles: true}));
                input.focus();
            }
            return;
        }

        var rejectOpen = closest(event.target, '[data-reject-open]');
        if (rejectOpen) {
            openRejectDialog(rejectOpen);
            return;
        }

        var modalClose = closest(event.target, '[data-modal-close]');
        if (modalClose) {
            var dialog = modalClose.closest('dialog');
            if (dialog) {
                dialog.close();
            }
            return;
        }

        if (event.target instanceof HTMLDialogElement && event.target.open) {
            event.target.close();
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

    function openRejectDialog(trigger) {
        var dialog = document.getElementById('reject-dialog');
        if (!dialog) {
            return;
        }
        var form = dialog.querySelector('[data-reject-form]');
        form.setAttribute('action', trigger.getAttribute('data-action'));
        dialog.querySelector('[data-reject-chore]').textContent = trigger.getAttribute('data-chore') || '';
        dialog.querySelector('[data-reject-executor]').textContent = trigger.getAttribute('data-executor') || '';
        var comment = form.querySelector('textarea[name="comment"]');
        comment.value = '';
        form.querySelector('[data-reject-counter]').textContent = '0';
        form.querySelectorAll('button[type="submit"]').forEach(function (button) {
            button.disabled = false;
        });
        if (typeof dialog.showModal === 'function') {
            dialog.showModal();
        } else {
            dialog.setAttribute('open', '');
        }
        comment.focus();
    }

    document.addEventListener('input', function (event) {
        var field = event.target;
        if (field instanceof HTMLTextAreaElement && field.closest('[data-reject-form]')) {
            field.closest('[data-reject-form]').querySelector('[data-reject-counter]').textContent =
                String(field.value.length);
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

    function currentValue(form, name) {
        var checked = form.querySelector('input[name="' + name + '"]:checked');
        if (checked) {
            return checked.value;
        }
        var field = form.querySelector('select[name="' + name + '"], input[name="' + name + '"]:not([type="radio"]):not([type="checkbox"])');
        return field ? field.value : null;
    }

    function syncConditional(scope) {
        scope.querySelectorAll('[data-show-if]').forEach(function (element) {
            var form = element.closest('form');
            if (!form) {
                return;
            }
            var rule = element.getAttribute('data-show-if').split(':');
            var visible = currentValue(form, rule[0]) === rule[1];
            element.hidden = !visible;
            element.querySelectorAll('input, select, textarea').forEach(function (field) {
                field.disabled = !visible;
            });
        });
    }

    document.addEventListener('change', function (event) {
        var form = event.target instanceof Element ? event.target.closest('form') : null;
        if (form) {
            syncConditional(form);
        }
    });

    document.addEventListener('change', function (event) {
        var input = event.target;
        if (!(input instanceof HTMLInputElement) || input.type !== 'file') {
            return;
        }
        var zone = input.closest('.dropzone');
        var label = zone ? zone.querySelector('[data-file-name]') : null;
        if (!zone || !label) {
            return;
        }
        if (!label.hasAttribute('data-default')) {
            label.setAttribute('data-default', label.textContent);
        }
        var file = input.files && input.files[0];
        zone.classList.toggle('has-file', Boolean(file));
        label.textContent = file
            ? file.name + ' · ' + Math.max(1, Math.round(file.size / 1024)) + ' КБ'
            : label.getAttribute('data-default');
    });

    ['dragenter', 'dragover'].forEach(function (type) {
        document.addEventListener(type, function (event) {
            var zone = closest(event.target, '.dropzone');
            if (zone) {
                zone.classList.add('is-dragover');
            }
        });
    });

    ['dragleave', 'drop'].forEach(function (type) {
        document.addEventListener(type, function (event) {
            var zone = closest(event.target, '.dropzone');
            if (zone) {
                zone.classList.remove('is-dragover');
            }
        });
    });

    window.addEventListener('pageshow', function () {
        document.querySelectorAll('button[type="submit"][disabled]').forEach(function (button) {
            button.disabled = false;
        });
    });

    function syncPresets(input) {
        document.querySelectorAll('[data-fill="' + input.id + '"]').forEach(function (chip) {
            chip.classList.toggle('is-active', chip.getAttribute('data-value') === input.value.trim());
        });
    }

    var PASSWORD_RULES = {
        length: function (value) {
            var length = Array.from(value).length;
            return length >= 8 && length <= 64;
        },
        letter: function (value) {
            return /\p{L}/u.test(value);
        },
        digit: function (value) {
            return /\p{Nd}/u.test(value);
        },
        special: function (value) {
            return /[^\p{L}\p{Nd}\s]/u.test(value);
        }
    };

    function syncPasswordRules(input) {
        var panel = document.querySelector('[data-password-rules="' + input.id + '"]');
        if (!panel) {
            return;
        }
        var items = panel.querySelectorAll('[data-rule]');
        var met = 0;
        items.forEach(function (item) {
            var check = PASSWORD_RULES[item.getAttribute('data-rule')];
            var ok = Boolean(check && check(input.value));
            item.classList.toggle('is-met', ok);
            if (ok) {
                met += 1;
            }
        });
        var total = items.length;
        panel.querySelector('[data-rules-count]').textContent = String(met);
        panel.querySelector('[data-rules-total]').textContent = String(total);
        var meter = panel.querySelector('[data-rules-meter]');
        meter.style.width = (total ? Math.round(met * 100 / total) : 0) + '%';
        panel.classList.toggle('is-complete', met === total);
        panel.setAttribute('data-level', String(met));
    }

    document.addEventListener('input', function (event) {
        if (event.target instanceof HTMLInputElement && event.target.id) {
            syncPresets(event.target);
            syncPasswordRules(event.target);
        }
    });

    document.addEventListener('DOMContentLoaded', function () {
        initDismissibleAlerts();
        syncConditional(document);
        document.querySelectorAll('[data-password-rules]').forEach(function (panel) {
            var input = document.getElementById(panel.getAttribute('data-password-rules'));
            if (input) {
                syncPasswordRules(input);
            }
        });
        document.querySelectorAll('[data-fill]').forEach(function (chip) {
            var input = document.getElementById(chip.getAttribute('data-fill'));
            if (input) {
                syncPresets(input);
            }
        });
    });
})();
