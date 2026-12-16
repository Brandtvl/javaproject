# Генерация журнала группы

Сервис собирает журнал группы в Excel из файлов: контингент (docx),
тематические планы (docx), расписание ФГОС (xlsx), выгрузка LXP (xlsx).

## Что нужно

- Java 17 или новее
- Maven 3.9+

## Как собрать

```
mvn clean package
```

Команда скачает библиотеки, прогонит тесты и соберёт файл `target/journal.jar`.

## Как запустить

```
java -jar target/journal.jar
```

Проверка: открыть http://localhost:8080/api/health, должно быть `{"status":"ok"}`.

### Если порт 8080 занят

Порт можно поменять через переменную окружения `PORT`.

Windows (cmd):
```
set PORT=8765
java -jar target/journal.jar
```

Windows (PowerShell):
```
$env:PORT=8765
java -jar target/journal.jar
```

Linux / macOS:
```
PORT=8765 java -jar target/journal.jar
```

Тогда адрес будет http://localhost:8765/api/health.

Узнать, кто занял порт (Windows): `netstat -ano | findstr :8080`, потом `tasklist /FI "PID eq <номер>"`.

## Структура

```
src/main/java/ru/practice/journal/
  Main.java      запуск сервера
  api/           обработчики запросов (HTTP)
  parser/        чтение входных файлов
  model/         классы с данными (студент, предмет и т.д.)
  excel/         сборка журнала в Excel
src/main/resources/public/   страницы фронта
src/test/java/               тесты
```

## Команда

- Илья: анализ требований
- Даня, Вова: бэкенд и тесты
- Егор: фронтенд

## Документы для команды

- [docs/API.md](docs/API.md) — адреса сервера для фронтенда
- [docs/CONTRIBUTING.md](docs/CONTRIBUTING.md) — как коммитить и делать Pull Request
- [docs/DEPLOY.md](docs/DEPLOY.md) — как выложить сервис на сервер (RuWeb + ISPmanager)
