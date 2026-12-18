package ru.practice.journal.parser;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

// Достаёт из PDF строки текста вместе с положением слов на странице.
//
// Зачем положение: в PDF нет таблиц, есть только буквы, нарисованные в нужных местах.
// Колонку таблицы ("название темы", "содержание", "часы") можно узнать только по тому,
// насколько слово далеко от левого края страницы (координата x).
//
// Как работает:
//   1. PDFBox по очереди отдаёт каждую букву с координатами (processTextPosition).
//   2. Буквы с одинаковой высотой (y) на странице = одна строка.
//   3. Внутри строки буквы идут слева направо; пробел или большой зазор = новое слово.
public class PdfLines {

    // Одно слово: текст и где оно начинается и кончается по горизонтали
    public static class Word {
        public final String text;
        public final float x;     // левый край
        public final float xEnd;  // правый край

        Word(String text, float x, float xEnd) {
            this.text = text;
            this.x = x;
            this.xEnd = xEnd;
        }

        // Середина слова: по ней удобно сравнивать числа в колонке "часы"
        public float center() {
            return (x + xEnd) / 2;
        }

        public boolean isNumber() {
            return text.matches("\\d+");
        }

        @Override
        public String toString() {
            return text + "@" + (int) x;
        }
    }

    // Одна строка страницы: слова слева направо
    public static class Line {
        public final List<Word> words = new ArrayList<>();

        public String text() {
            StringBuilder sb = new StringBuilder();
            for (Word w : words) {
                if (sb.length() > 0) {
                    sb.append(' ');
                }
                sb.append(w.text);
            }
            return sb.toString();
        }

        // Текст только тех слов, что левее границы x (первая колонка таблицы)
        public String textBefore(float border) {
            StringBuilder sb = new StringBuilder();
            for (Word w : words) {
                if (w.x < border) {
                    if (sb.length() > 0) {
                        sb.append(' ');
                    }
                    sb.append(w.text);
                }
            }
            return sb.toString();
        }

        @Override
        public String toString() {
            return words.toString();
        }
    }

    // Одна буква с координатами
    private static class Letter {
        final int page;
        final float x, y, width;
        final String text;

        Letter(int page, TextPosition t) {
            this.page = page;
            this.x = t.getXDirAdj();
            this.y = t.getYDirAdj();
            this.width = t.getWidthDirAdj();
            this.text = t.getUnicode();
        }
    }

    // Все строки документа по порядку: страница за страницей, сверху вниз
    public static List<Line> read(PDDocument document) throws IOException {
        List<Letter> letters = new ArrayList<>();

        // PDFTextStripper умеет обходить все буквы документа.
        // Мы не берём его готовый текст, а просто складываем буквы в свой список.
        PDFTextStripper stripper = new PDFTextStripper() {
            @Override
            protected void processTextPosition(TextPosition text) {
                letters.add(new Letter(getCurrentPageNo(), text));
            }
        };
        stripper.getText(document);

        // Сортируем: страница, потом сверху вниз
        letters.sort(Comparator.comparingInt((Letter l) -> l.page).thenComparingDouble(l -> l.y));

        List<Line> lines = new ArrayList<>();
        List<Letter> current = new ArrayList<>();
        for (Letter letter : letters) {
            if (!current.isEmpty()) {
                Letter first = current.get(0);
                // Другая страница или буква заметно ниже — началась новая строка
                if (letter.page != first.page || letter.y - first.y > 2.5f) {
                    lines.add(toLine(current));
                    current = new ArrayList<>();
                }
            }
            current.add(letter);
        }
        if (!current.isEmpty()) {
            lines.add(toLine(current));
        }
        return lines;
    }

    // Буквы одной строки -> слова
    private static Line toLine(List<Letter> letters) {
        letters.sort(Comparator.comparingDouble(l -> l.x));

        Line line = new Line();
        StringBuilder word = new StringBuilder();
        float start = 0;
        float end = 0;
        for (Letter l : letters) {
            boolean space = l.text.isBlank();
            boolean gap = word.length() > 0 && l.x - end > 1.5f; // буквы далеко друг от друга
            // "веб-" из одной колонки вплотную к "Содержание" из соседней: перенос + заглавная буква
            boolean afterHyphen = word.length() > 0 && word.charAt(word.length() - 1) == '-'
                    && Character.isUpperCase(l.text.charAt(0)) && l.x > end;

            if ((space || gap || afterHyphen) && word.length() > 0) {
                line.words.add(new Word(word.toString(), start, end));
                word.setLength(0);
            }
            if (!space) {
                if (word.length() == 0) {
                    start = l.x;
                }
                word.append(l.text);
                end = l.x + l.width;
            }
        }
        if (word.length() > 0) {
            line.words.add(new Word(word.toString(), start, end));
        }
        return line;
    }
}
