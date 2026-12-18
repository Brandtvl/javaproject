package ru.practice.journal.parser;

import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import ru.practice.journal.model.GroupInfo;
import ru.practice.journal.model.Student;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Чтение контингента (docx).
//
// В файле нет таблицы, это обычный текст, один абзац = одна строка:
//   2 семестр 25-26
//   Группа для журнала: 2Р1-НН-9.24 - 2 курс на базе 9 класса
//   Бессонов Лаврентий Дорофеевич
//   Верещагин Пантелеймон Прокофьевич - приказ о переводе № 202604/01/2-ФНН от 01.04.2026 (из группы!)
//   ...
// После строки "Группа для журнала" идут студенты этой группы.
public class ContingentParser {

    // Номер приказа: всё после "№" до пробела
    private static final Pattern NUMBER = Pattern.compile("№\\s*(\\S+)");

    // Дата приказа: после слова "от" (бывает и "ОТ"), формат дд.мм.гггг
    private static final Pattern DATE = Pattern.compile(
            "от\\s+(\\d{2}\\.\\d{2}\\.\\d{4})",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    // Читает файл и возвращает студентов нужной группы
    public List<Student> parse(InputStream in, String groupName) throws IOException {
        List<Student> students = new ArrayList<>();

        try (XWPFDocument doc = OfficeFiles.openWord(in, "контингента")) {
            boolean ourGroup = false; // сейчас читаем строки нашей группы?

            for (XWPFParagraph paragraph : doc.getParagraphs()) {
                String text = paragraph.getText().trim();

                if (text.isEmpty()) {
                    continue; // пустые строки пропускаем
                }

                if (text.startsWith("Группа для журнала")) {
                    // началась группа: наша или нет
                    ourGroup = text.contains(groupName);
                    continue;
                }

                if (ourGroup) {
                    students.add(parseStudent(text));
                }
            }
        }

        return students;
    }

    // Семестр: "2 семестр 25-26"
    private static final Pattern SEMESTER = Pattern.compile("(\\d)\\s*семестр\\s*(\\d{2})-\\d{2}");

    // Курс: "... 2Р1-НН-9.24 - 2 курс на базе 9 класса"
    private static final Pattern COURSE = Pattern.compile("(\\d)\\s*курс");

    // Семестр, учебный год и курс группы — для шапки зачётной ведомости.
    // Если курса в файле нет, берём первую цифру номера группы ("2Р1-..." -> 2).
    public GroupInfo readGroupInfo(InputStream in, String groupName) throws IOException {
        int semester = 0;
        int yearStart = 0;
        int course = 0;
        try (XWPFDocument doc = OfficeFiles.openWord(in, "контингента")) {
            for (XWPFParagraph paragraph : doc.getParagraphs()) {
                String text = paragraph.getText().trim();
                Matcher sem = SEMESTER.matcher(text);
                if (semester == 0 && sem.find()) {
                    semester = Integer.parseInt(sem.group(1));
                    yearStart = 2000 + Integer.parseInt(sem.group(2));
                }
                Matcher c = COURSE.matcher(text);
                if (text.startsWith("Группа для журнала") && text.contains(groupName) && c.find()) {
                    course = Integer.parseInt(c.group(1));
                }
            }
        }
        if (course == 0 && !groupName.isEmpty() && Character.isDigit(groupName.charAt(0))) {
            course = groupName.charAt(0) - '0';
        }
        return new GroupInfo(semester, yearStart, course);
    }

    // Разбирает одну строку: "ФИО" или "ФИО - приказ ..."
    Student parseStudent(String line) {
        int dash = line.indexOf(" - ");
        if (dash < 0) {
            // приказа нет, вся строка = ФИО
            return new Student(line.trim(), null, null, null);
        }

        String fio = line.substring(0, dash).trim();
        String order = line.substring(dash + 3).trim(); // текст после " - "

        String type = findOrderType(order);

        String number = null;
        Matcher numberMatcher = NUMBER.matcher(order);
        if (numberMatcher.find()) {
            number = numberMatcher.group(1);
        }

        LocalDate date = null;
        Matcher dateMatcher = DATE.matcher(order);
        if (dateMatcher.find()) {
            date = LocalDate.parse(dateMatcher.group(1), DATE_FORMAT);
        }

        return new Student(fio, type, number, date);
    }

    // По тексту приказа понимаем его вид
    private String findOrderType(String order) {
        String lower = order.toLowerCase();
        if (lower.contains("перевод")) {
            return "перевод";
        }
        if (lower.contains("отчисл")) {
            return "отчисление";
        }
        if (order.startsWith("АО") || lower.contains("академ")) {
            return "академический отпуск";
        }
        if (lower.contains("зачисл")) {
            return "зачисление"; // студент пришёл в группу с этой даты
        }
        return "другое";
    }
}
