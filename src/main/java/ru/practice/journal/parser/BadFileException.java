package ru.practice.journal.parser;

// Ошибка "файл не тот или испорчен". Текст написан для человека по-русски,
// его можно сразу показать на сайте. Например: "В файле успеваемости нет листа «Отчет»".
public class BadFileException extends RuntimeException {

    public BadFileException(String message) {
        super(message);
    }
}
