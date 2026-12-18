# API сервиса «Журнал группы»

Документ для фронтенда: какие адреса есть у сервера, что им отправлять и что они отвечают.

Статусы адресов:

- ✅ **готово** — уже работает в `main`, можно вызывать.
- 🚧 **в разработке** — адреса ещё нет, но формат уже договорён. Можно делать страницу,
  а пока сервер не готов, будет приходить ошибка 404.

| Метод  | Адрес            | Что делает                              | Статус |
|--------|------------------|-----------------------------------------|--------|
| GET    | `/api/health`    | проверка, что сервер живой              | ✅ |
| GET    | `/api/subjects`  | список предметов                        | ✅ |
| POST   | `/api/subjects`  | добавить предмет                        | ✅ |
| DELETE | `/api/subjects`  | удалить предмет                         | ✅ |
| GET    | `/api/teachers`  | список преподавателей                   | ✅ |
| POST   | `/api/teachers`  | добавить преподавателя                  | ✅ |
| DELETE | `/api/teachers`  | удалить преподавателя                   | ✅ |
| POST   | `/api/groups`    | список групп из файла успеваемости      | ✅ |
| POST   | `/api/journal`   | собрать журнал одной группы, .xlsx      | ✅ |
| POST   | `/api/journals`  | журналы на все группы, архив .zip       | ✅ |

## Общие правила

- Сервер и страницы работают на одном адресе, например `http://localhost:8765`.
  Поэтому в `fetch` пишем адрес **без** хоста: `fetch('/api/teachers')`.
- Свои страницы кладём в папку `src/main/resources/public`.
  Файл `public/journal.html` откроется по адресу `http://localhost:8765/journal.html`.
- Данные сервер принимает и отдаёт в JSON (кроме загрузки файлов и скачивания журнала).
- Если что-то не так, сервер отвечает кодом ошибки (400 или 404) и JSON с текстом:

  ```json
  { "error": "Введите ФИО преподавателя" }
  ```

  Этот текст уже написан для человека, его можно сразу показать на странице.
- Коды ответов:
  - `200` — всё хорошо;
  - `201` — создано (после добавления);
  - `400` — ошибка в данных (пустое поле, неверный файл и т.п.);
  - `404` — не найдено (или адрес ещё не сделан);
  - `500` — ошибка на сервере. Показать «Ошибка сервера» и написать бэкендерам.
- Справочники (предметы, преподаватели) хранятся в памяти сервера.
  После перезапуска сервера всё возвращается к исходному списку.

Удобная функция для показа ответа (можно скопировать к себе):

```js
// Возвращает текст ошибки или null, если всё хорошо
async function getError(response) {
    if (response.ok) {
        return null;
    }
    try {
        const data = await response.json();
        return data.error || ('Ошибка ' + response.status);
    } catch (e) {
        return 'Ошибка ' + response.status;
    }
}
```

---

## GET /api/health ✅

Проверка, что сервер запущен.

```js
const response = await fetch('/api/health');
const data = await response.json();
console.log(data.status); // "ok"
```

Ответ `200`:

```json
{ "status": "ok" }
```

---

## Предметы

У предмета два названия:

- `fgosName` — официальное название по ФГОС, с кодом. Его и показываем в журнале.
- `otherName` — как предмет называется в расписании (например «Физ-ра»). Может быть пустым `""`.

### GET /api/subjects ✅

Список всех предметов. Нужен, например, для выпадающего списка при добавлении преподавателя.

```js
const response = await fetch('/api/subjects');
const subjects = await response.json();

const select = document.getElementById('subject');
for (const subject of subjects) {
    const option = document.createElement('option');
    option.value = subject.fgosName;
    option.textContent = subject.fgosName;
    select.appendChild(option);
}
```

Ответ `200` (массив):

```json
[
  { "fgosName": "ОГСЭ.03 Психология общения", "otherName": "Психология общения" },
  { "fgosName": "ОГСЭ.05 Физическая культура", "otherName": "Физ-ра" }
]
```

### POST /api/subjects ✅

Добавить предмет. Тело запроса — JSON.

| Поле        | Обязательное | Пример                     |
|-------------|--------------|----------------------------|
| `fgosName`  | да           | `"ОП.12 Базы данных"`      |
| `otherName` | нет          | `"БД"`                     |

```js
const response = await fetch('/api/subjects', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ fgosName: 'ОП.12 Базы данных', otherName: 'БД' })
});
const error = await getError(response);
if (error) {
    alert(error);
}
```

Ответ `201`:

```json
{ "fgosName": "ОП.12 Базы данных", "otherName": "БД" }
```

Ошибки:

| Код | Текст `error`                          | Когда                           |
|-----|----------------------------------------|---------------------------------|
| 400 | `Введите название предмета по ФГОС`    | `fgosName` пустой               |
| 400 | `Такой предмет уже есть`               | предмет с таким именем уже есть |

### DELETE /api/subjects?fgosName=... ✅

Удалить предмет. Название передаём в адресе, обязательно через `encodeURIComponent`
(в названиях есть пробелы и точки).

```js
const url = '/api/subjects?fgosName=' + encodeURIComponent('ОП.12 Базы данных');
const response = await fetch(url, { method: 'DELETE' });
```

Ответ `200`:

```json
{ "status": "ok" }
```

Ошибки:

| Код | Текст `error`                                     | Когда                                  |
|-----|---------------------------------------------------|----------------------------------------|
| 404 | `Предмет не найден`                               | такого предмета нет                    |
| 400 | `Сначала удалите преподавателей этого предмета`   | у предмета ещё есть преподаватели      |

---

## Преподаватели

Преподаватель = ФИО с инициалами + предмет (`fgosName` предмета).
Один человек может вести несколько предметов, тогда это несколько записей.

### GET /api/teachers ✅

```js
const response = await fetch('/api/teachers');
const teachers = await response.json();
```

Ответ `200` (массив):

```json
[
  { "fio": "Курицына К.Е.", "subject": "ОГСЭ.03 Психология общения" },
  { "fio": "Поташенкова Т.А.", "subject": "ОГСЭ.04 Иностранный язык в профессиональной деятельности" }
]
```

### POST /api/teachers ✅

Добавить преподавателя. Тело запроса — JSON.

| Поле      | Обязательное | Пример                          |
|-----------|--------------|---------------------------------|
| `fio`     | да           | `"Иванов И.И."`                 |
| `subject` | да           | `"ОП.10 Численные методы"` — ровно как `fgosName` из `/api/subjects` |

```js
const response = await fetch('/api/teachers', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ fio: 'Иванов И.И.', subject: 'ОП.10 Численные методы' })
});
const error = await getError(response);
```

Ответ `201`:

```json
{ "fio": "Иванов И.И.", "subject": "ОП.10 Численные методы" }
```

Ошибки:

| Код | Текст `error`                  | Когда                                   |
|-----|--------------------------------|-----------------------------------------|
| 400 | `Введите ФИО преподавателя`    | `fio` пустой                            |
| 400 | `Выберите предмет из списка`   | такого предмета нет в `/api/subjects`   |
| 400 | `Такой преподаватель уже есть` | такая пара ФИО + предмет уже есть       |

### DELETE /api/teachers?fio=...&subject=... ✅

```js
const url = '/api/teachers?fio=' + encodeURIComponent('Иванов И.И.')
          + '&subject=' + encodeURIComponent('ОП.10 Численные методы');
const response = await fetch(url, { method: 'DELETE' });
```

Ответ `200`:

```json
{ "status": "ok" }
```

Ошибки:

| Код | Текст `error`              | Когда                             |
|-----|----------------------------|-----------------------------------|
| 404 | `Преподаватель не найден`  | нет такой пары ФИО + предмет      |

Готовый пример страницы с предметами и преподавателями: `src/main/resources/public/teachers.html`.

---

## POST /api/groups ✅

Список групп из файла успеваемости (выгрузка LXP, `academic_performance.xlsx`).
Нужен, чтобы Валентина выбирала группу из списка, а не вводила руками.

Почему POST, а не GET: группы берутся из файла, а файл можно отправить только в теле запроса.

Тело запроса — `multipart/form-data` (то есть `FormData`), одно поле:

| Поле                  | Что это                        |
|-----------------------|--------------------------------|
| `academicPerformance` | файл успеваемости LXP (.xlsx)  |

```js
// <input type="file" id="academicPerformance" accept=".xlsx">
// <select id="group"></select>
document.getElementById('academicPerformance').addEventListener('change', async () => {
    const formData = new FormData();
    formData.append('academicPerformance', document.getElementById('academicPerformance').files[0]);

    // Content-Type НЕ указываем: браузер сам поставит нужный для FormData
    const response = await fetch('/api/groups', { method: 'POST', body: formData });
    const error = await getError(response);
    if (error) {
        alert(error);
        return;
    }

    const groups = await response.json();
    const select = document.getElementById('group');
    select.innerHTML = '';
    for (const group of groups) {
        const option = document.createElement('option');
        option.value = group;
        option.textContent = group;
        select.appendChild(option);
    }
});
```

Ответ `200` (массив строк, по алфавиту):

```json
["2П1-НН-9.24", "2Р1-НН-9.24"]
```

Ошибки:

| Код | Текст `error`                              | Когда                            |
|-----|--------------------------------------------|----------------------------------|
| 400 | `Загрузите файл успеваемости`              | файл не выбран                   |
| 400 | `Файл успеваемости пустой`                 | загружен файл 0 байт             |
| 400 | `Файл успеваемости не открывается. Нужен файл Excel (.xlsx)` | файл не того формата / битый |
| 400 | `В файле успеваемости нет листа «Отчет»`   | загружен не тот xlsx             |
| 400 | `Не удалось прочитать файл успеваемости`   | любая другая ошибка чтения       |

---

## POST /api/journal ✅

Главный адрес: собирает журнал группы и отдаёт готовый Excel-файл.

Тело запроса — `multipart/form-data` (`FormData`), 6 полей:

| Поле                  | Что это                                | Формат |
|-----------------------|----------------------------------------|--------|
| `contingent`          | контингент (список студентов, приказы) | .docx  |
| `thematicPlan`        | необязательно: тематические планы, можно сразу несколько файлов (PDF «Комплект РП …» и/или .docx). Если не прислать, берутся файлы, сохранённые на сервере (`/api/plans`). Предмет ищется по названию во всех файлах | .pdf / .docx |
| `fgos`                | расписание и учебный план ФГОС         | .xlsx  |
| `academicPerformance` | успеваемость (выгрузка LXP)            | .xlsx  |
| `group`               | номер группы, текст, например `2Р1-НН-9.24` | текст |
| `scheduleGroup`       | необязательно: как группа подписана в недельной сетке расписания, например `2Д/24-1`. Нужно, если для группы нет листа «Расписание общее» | текст |

Имена полей важны: сервер ищет файлы именно по ним.

Ответ `200`: сам файл журнала (не JSON).

- `Content-Type: application/vnd.openxmlformats-officedocument.spreadsheetml.sheet`
- `Content-Disposition: attachment; filename="journal.xlsx"; filename*=UTF-8''<Журнал 2Р1-НН-9.24.xlsx в кодировке UTF-8>`

  Два имени, потому что в обычном `filename` русские буквы нельзя. Браузер возьмёт
  настоящее имя из `filename*` («Журнал 2Р1-НН-9.24.xlsx»). При скачивании через `fetch`
  имя всё равно задаём сами в `link.download` (см. пример ниже).

Размер файлов: каждый до 50 МБ, все вместе до 100 МБ.

Готовая простая форма для проверки: `src/main/resources/public/index.html`
(открывается на главной странице `http://localhost:8765`).

Пример: форма + скачивание файла.

```html
<form id="journalForm">
    <p>Контингент (.docx): <input type="file" name="contingent" accept=".docx"></p>
    <p>Тематические планы (.docx): <input type="file" name="thematicPlan" accept=".docx"></p>
    <p>Расписание ФГОС (.xlsx): <input type="file" name="fgos" accept=".xlsx"></p>
    <p>Успеваемость LXP (.xlsx): <input type="file" name="academicPerformance" accept=".xlsx"></p>
    <p>Группа: <input type="text" name="group" value="2Р1-НН-9.24"></p>
    <button type="submit">Сформировать журнал</button>
</form>
<p id="message"></p>
```

```js
document.getElementById('journalForm').addEventListener('submit', async (event) => {
    event.preventDefault(); // чтобы страница не перезагрузилась

    const message = document.getElementById('message');
    message.textContent = 'Собираем журнал...';

    // FormData сам соберёт все поля формы по их name
    const formData = new FormData(event.target);

    // Content-Type НЕ указываем: браузер сам поставит multipart/form-data
    const response = await fetch('/api/journal', { method: 'POST', body: formData });

    const error = await getError(response);
    if (error) {
        message.textContent = error;
        return;
    }

    // Ответ — файл. Получаем его как blob и «нажимаем» на ссылку для скачивания
    const blob = await response.blob();
    const link = document.createElement('a');
    link.href = URL.createObjectURL(blob);
    link.download = 'Журнал ' + formData.get('group') + '.xlsx';
    link.click();
    URL.revokeObjectURL(link.href);

    message.textContent = 'Готово, файл скачан';
});
```

Ошибки (`400`, JSON `{ "error": "..." }`):

| Текст `error`                                        | Когда                                  |
|------------------------------------------------------|----------------------------------------|
| `Загрузите файл контингента`                         | нет поля `contingent`                  |
| `Загрузите файл тематических планов`                 | нет поля `thematicPlan`                |
| `Загрузите файл расписания ФГОС`                     | нет поля `fgos`                        |
| `Загрузите файл успеваемости`                        | нет поля `academicPerformance`         |
| `Укажите группу`                                     | поле `group` пустое                    |
| `Файл <какой> пустой`                                | загружен файл 0 байт                   |
| `Файл <какой> не открывается. Нужен файл Excel (.xlsx)` / `Word (.docx)` | файл не того формата или битый |
| `В файле <какого> нет листа «<лист>»`                | нет листа «Отчет», «Уч планы» или «Расписание общее» |
| `В файле успеваемости на листе «Отчет» нет столбца «<столбец>» (ожидаем его в столбце <буква>)` | столбцы переставили или удалили |
| `В файле успеваемости в строке <N> оценка «<текст>» — не число` | в столбце оценки не число     |
| `В файле тематических планов не найдено ни одного «Тематический план ...»` | загружен не тот docx |
| `Не удалось прочитать файлы. Проверьте, что они правильные` | любая другая ошибка чтения      |
| `В файле контингента нет студентов группы <группа>`  | группа указана неверно                 |

Сборка журнала может занять несколько секунд, поэтому на время запроса лучше
показывать «Собираем журнал...» и блокировать кнопку.

Если какие-то тематические планы не подошли ни к одному предмету журнала, сервер всё равно
отдаёт файл, а в заголовке ответа `X-Subject-Warnings` присылает список предупреждений
(текст в Base64, потому что в заголовках нельзя русские буквы).

---

## POST /api/journals ✅

Журналы на **все** группы из файла успеваемости за один раз. Отдаёт архив `.zip`,
внутри `Журнал <группа>.xlsx` на каждую группу.

Тело запроса — те же 4 файла, что и у `/api/journal` (`contingent`, `thematicPlan`, `fgos`,
`academicPerformance`). Поле `group` не нужно.

Ответ `200`: архив (не JSON).

- `Content-Type: application/zip`
- `Content-Disposition: attachment; filename="journals.zip"`
- `X-Subject-Warnings` (если есть): какие группы пропущены и почему, текст в Base64.
  Например, группы нет в контингенте — её журнал не собирается, остальные собираются.

Прочитать предупреждения на странице:

```js
const warnings = response.headers.get('X-Subject-Warnings');
if (warnings) {
    const text = new TextDecoder().decode(Uint8Array.from(atob(warnings), ch => ch.charCodeAt(0)));
    message.textContent += ' Пропущено: ' + text;
}
```

Ошибки (`400`, JSON `{ "error": "..." }`):

| Текст `error`                                        | Когда                                  |
|------------------------------------------------------|----------------------------------------|
| `Загрузите все 4 файла`                              | не хватает хотя бы одного файла        |
| `Не получилось собрать ни одного журнала. <причины>` | ни одна группа не собралась            |
| ошибки про пустой / битый файл, как у `/api/journal` | файл не тот                            |

Готовый пример: кнопка «Журналы на все группы (ZIP)» в `src/main/resources/public/index.html`.


## Тематические планы на сервере ✅

Файлы планов хранятся на сервере в папке `PLANS_DIR` (по умолчанию `./plans`) и не пропадают после перезапуска. Если в `/api/journal` не прислать `thematicPlan`, журнал собирается по этим файлам.

| Метод  | Путь                 | Что делает |
|--------|----------------------|------------|
| GET    | `/api/plans`         | список: `[{"name": "Комплект РП ОП.pdf", "size": 1384543}]` |
| POST   | `/api/plans`         | загрузить один или несколько файлов, поле `files` (multipart). Файл с тем же именем заменяется. Ответ 201 и новый список. Не .pdf/.docx — 400 |
| DELETE | `/api/plans?name=…`  | удалить файл. Ответ — новый список, нет файла — 404 |
