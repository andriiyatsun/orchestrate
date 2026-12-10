# Веб-інтерфейс (Thymeleaf)

Сторінки рендерить сервер: контролери лежать у підпакетах `web` модулів, шаблони — у
`src/main/resources/templates`, стилі та скрипт — у `src/main/resources/static`.
Окремої збірки фронтенду немає: інтерфейс запускається разом із застосунком.

## Сторінки

| Адреса | Шаблон | Що робить |
|---|---|---|
| `/login`, `/register` | `login.html`, `register.html` | Вхід і реєстрація |
| `/households` | `households/list.html` | Картки домогосподарств, приєднання за кодом |
| `/households/new` | `households/create-form.html` | Створення дому |
| `/households/{id}/board` | `chores/board.html` | Дошка обов’язків, лічильники, код запрошення |
| `/households/{id}/chores/new`, `.../{choreId}/edit` | `chores/create-form.html`, `chores/edit-form.html` | Створення і зміна обов’язку |
| `/households/{id}/chores/{choreId}` | `chores/detail.html` | Поточний відповідальний, ротація, група, історія |
| `/households/{id}/chores/{choreId}/swaps` | `swaps/list.html`, `swaps/edit-form.html` | Запити на обмін чергою |
| `/households/{id}/confirmations` | `chores/confirmations.html` | Підтвердження виконань |
| `/households/{id}/statistics` | `chores/statistics.html` | Статистика за період зі швидким вибором періоду |
| `/households/{id}/photos` | `photos/list.html` | Аналіз фото кімнати та історія аналізів |
| `/households/{id}/import` | `chores/import.html` | Імпорт обов’язків із CSV і звіт про пропущені рядки |
| `/households/{id}/members` | `households/members.html` | Мешканці та їхні права |
| `/households/{id}/settings` | `households/settings.html` | Перейменування, передача власності, вихід, видалення дому |
| `/profile` | `profile.html` | Особисті дані, пароль, видалення акаунта |
| `/admin/users`, `/admin/audit` | `admin/users.html`, `admin/audit.html` | Користувачі та експорт журналу аудиту (роль `ADMIN`) |

## Спільні фрагменти

- `fragments/layout.html` — `head`, шапка, флеш-повідомлення, підвал;
- `fragments/household.html` — вкладки розділів домогосподарства;
- `fragments/admin.html` — вкладки адміністрування;
- `fragments/icons.html` — вбудовані SVG-іконки;
- `fragments/ui.html` — аватар з ініціалом;
- `chores/fragments.html`, `swaps/fragments.html` — поля форм обов’язку та обміну.

## Стилі та скрипт

`static/css/app.css` — єдина таблиця стилів: змінні кольорів (світла й темна тема через
`prefers-color-scheme`), компоненти (кнопки, картки, таблиці, форми, бейджі) і сторінкові блоки.

`static/js/app.js` лише покращує сторінки, без нього все працює:

- меню на вузьких екранах (`data-nav-toggle`);
- закриття флеш-повідомлень;
- підтвердження небезпечних дій (`data-confirm` на формі);
- копіювання коду запрошення (`data-copy`);
- типові інтервали в формі обов’язку (`data-fill`);
- приховування номера циклу для постійного обміну (`data-show-if`);
- назва вибраного файлу в зоні завантаження;
- блокування повторного надсилання форми.

Політика CSP дозволяє лише власні скрипти й стилі (`script-src 'self'; style-src 'self'`), тому в
шаблонах немає вбудованих `<script>` і атрибутів `style`.
