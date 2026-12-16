# Как работать с репозиторием (для команды, Windows)

Коротко: **у каждой задачи своя ветка → коммиты → push → Pull Request → Вова проверяет и мержит.**
В ветку `main` напрямую не пишем.

## 1. Один раз: подготовка

1. Установить:
   - Git: https://git-scm.com/download/win (все галочки по умолчанию);
   - Java 17 (Temurin): https://adoptium.net;
   - Maven: https://maven.apache.org/download.cgi (распаковать и добавить папку `bin` в PATH).

   Проверка в командной строке (cmd):
   ```
   git --version
   java -version
   mvn -version
   ```

2. Представиться git'у (имя и почта — как в вашем аккаунте GitHub):
   ```
   git config --global user.name "Ваш логин на GitHub"
   git config --global user.email "почта@от-github.com"
   ```
   Почту можно взять в GitHub: Settings → Emails.
   Если там включено «Keep my email addresses private», берите адрес вида `12345+login@users.noreply.github.com`.

3. Попросить Вову добавить вас в репозиторий (Settings → Collaborators) и принять приглашение на почте.

4. Скачать проект (один раз):
   ```
   cd C:\Users\ВашеИмя
   git clone https://github.com/Brandtvl/javaproject.git
   cd javaproject
   ```
   При первом `push` откроется окно входа в GitHub — войдите через браузер.

## 2. Перед каждой новой задачей

Всегда начинаем со свежего `main`:

```
cd C:\Users\ВашеИмя\javaproject
git checkout main
git pull
```

Создаём свою ветку. Имя: `ваше-имя/что-делаете`, латиницей, без пробелов:

```
git checkout -b egor/journal-page
```

Примеры: `egor/journal-page`, `danya/groups-api`, `vova/tests-teachers`.

## 3. Где что лежит

```
src/main/resources/public/      страницы фронта (html, css, js) — сюда Егор
src/main/java/ru/practice/journal/
  api/        адреса сервера (/api/...)
  parser/     чтение входных файлов
  excel/      сборка журнала
src/test/java/                  тесты
docs/API.md                     какие адреса есть у сервера
```

Файл `public/journal.html` открывается по адресу `http://localhost:8765/journal.html`.

## 4. Запуск и проверка

Собрать (заодно прогоняются тесты):

```
mvn clean package
```

В конце должно быть `BUILD SUCCESS`. Если `BUILD FAILURE` — что-то сломано, читаем ошибку выше.

Запустить сервер (cmd):

```
set PORT=8765
java -jar target\journal.jar
```

В PowerShell вместо `set` пишем `$env:PORT=8765`.

Открыть в браузере `http://localhost:8765/` и свою страницу.
Остановить сервер: `Ctrl + C` в окне командной строки.

> Поменяли html/js — нужно снова `mvn clean package` и перезапустить сервер,
> иначе браузер покажет старую версию.
> Если порт занят, возьмите другой: `set PORT=8766`.

## 5. Сохранить работу: commit и push

Посмотреть, что изменилось:

```
git status
```

Добавить файлы и сделать коммит:

```
git add .
git commit -m "Страница загрузки файлов для журнала"
```

Отправить ветку на GitHub (первый раз для новой ветки):

```
git push -u origin egor/journal-page
```

Дальше в этой же ветке достаточно просто `git push`.

### Как называть коммиты

- По-русски, коротко, **что сделано**: «Добавил форму загрузки файлов», «Исправил кнопку удаления».
- Один коммит — одно законченное изменение. Не «правки», «fix», «123».
- Коммитить можно часто, хоть каждые полчаса.

Не добавляйте в коммит: папку `target/`, файлы `.idea/`, `.env`, пароли, личные файлы.
`target/` уже в `.gitignore`, git его не увидит.

## 6. Pull Request (PR)

1. После `git push` откройте https://github.com/Brandtvl/javaproject — сверху появится
   жёлтая плашка **Compare & pull request**. Нажмите её.
2. Проверьте: `base: main` ← `compare: ваша-ветка`.
3. Заголовок — что сделано. В описании: что сделали и как проверить.
4. Справа в **Reviewers** выберите `Brandtvl` (Вова).
5. **Create pull request**.
6. Подождите, пока внизу пройдёт проверка **CI** (зелёная галочка ✔).
   Красный крестик ✖ — сборка или тесты упали, нажмите **Details**, посмотрите ошибку,
   исправьте в той же ветке, сделайте commit и push — PR обновится сам.

**Сами не нажимайте Merge.** Мержит Вова после проверки.

Попросили что-то поправить в PR — правим в той же ветке, `commit` + `push`. Новый PR не нужен.

После того как PR смержили, для следующей задачи начинаем с шага 2 (свежий `main`, новая ветка).

## 7. Если что-то пошло не так

- **Конфликт** (`CONFLICT` при `git pull`, или GitHub пишет «This branch has conflicts»):
  ничего не удаляйте и не делайте `--force`, просто напишите Вове.
  Отменить начатое слияние: `git merge --abort`.
- **`rejected` при push**: сначала `git pull`, потом снова `git push`.
  Если после `git pull` появился конфликт — см. пункт выше.
- **Закоммитили не в ту ветку / в main**: не пушьте, напишите Вове.
- **Не знаете, в какой вы ветке**: `git branch` (текущая отмечена `*`).

## Шпаргалка

```
git checkout main
git pull
git checkout -b имя/задача
... работаем ...
mvn clean package
git add .
git commit -m "Что сделано"
git push -u origin имя/задача
→ GitHub → Compare & pull request → Reviewer: Brandtvl
```
