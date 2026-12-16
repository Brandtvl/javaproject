package ru.practice.journal.excel;

// Ошибка в данных, текст которой можно сразу показать пользователю.
// Например: "В файле контингента нет студентов группы 2Р1-НН-9.24".
public class JournalException extends RuntimeException {

    public JournalException(String message) {
        super(message);
    }
}
