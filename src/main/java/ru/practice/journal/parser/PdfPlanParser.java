package ru.practice.journal.parser;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import ru.practice.journal.model.Topic;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Чтение тематических планов из PDF ("Комплект РП ... 54.02.01 Дизайн 2026-27.pdf").
//
// Что внутри файла:
//   заголовок  "2.2. Тематический план и содержание учебной дисциплины ОП.05 История дизайна"
//   таблица:   | Наименование тем | Содержание | Часы | (практическая подготовка) | Коды |
//   Темы:      "1.1. Древние дизайн и"  (название переносится на следующие строки)
//              рядом "Содержание учебного материала   2"  <- 2 = часы всей темы
//   В конце семестра строка "Итого за семестр 44".
// У профессиональных модулей внутри плана несколько МДК ("МДК 01.01 ..."),
// у практик заголовок "Тематический план учебной практики" и строкой ниже "ПМ.01 ...".
//
// Результат: название предмета -> список семестров, семестр = список тем.
// Какой семестр нужен, решает PlanRepository (по часам из расписания ФГОС).
public class PdfPlanParser {

    // Если не нашли, где начинается колонка "Содержание", считаем, что примерно тут
    private static final float DEFAULT_CONTENT_X = 150;
    // Текст колонки "Содержание" бывает левее самого слова "Содержание" на несколько пунктов
    private static final float COLUMN_MARGIN = 8;
    // На сколько число может отойти от середины колонки "часы" (в пунктах PDF)
    private static final float HOURS_TOLERANCE = 25;

    // ---- Что сейчас читаем ----
    private final Map<String, List<List<Topic>>> result = new LinkedHashMap<>();
    private List<List<Topic>> semesters;  // семестры текущего предмета
    private List<Topic> semester;         // темы текущего семестра
    private Topic topic;                  // текущая тема (null = сейчас не внутри темы)
    private boolean topicHoursFixed;      // часы темы уже взяли из строки "Содержание ..."
    private boolean topicHasContent;      // у темы уже была строка "Содержание ..."
    private String section;               // текущий раздел
    // Часы практики каждой темы ("В том числе практических занятий N") и "Итого" семестра.
    // В одних планах практика уже входит в часы темы, в других её надо прибавить — см. closeSemester()
    private final Map<Topic, Integer> practice = new HashMap<>();
    private int semesterTotal = -1;

    // Заголовок плана может переноситься на 2-3 строки: собираем его до шапки таблицы
    private StringBuilder title;
    private String titleKind;             // "" для дисциплин, "УП"/"ПП" для практик

    // ---- Где колонки (меняется от таблицы к таблице) ----
    private float contentX = DEFAULT_CONTENT_X; // левый край колонки "Содержание"
    private float hoursX = -1;                  // середина колонки "часы" (-1 = пока не знаем)

    public Map<String, List<List<Topic>>> parse(InputStream in) throws IOException {
        try (PDDocument document = Loader.loadPDF(in.readAllBytes())) {
            for (PdfLines.Line line : PdfLines.read(document)) {
                readLine(line);
            }
        }
        finishSubject();
        return result;
    }

    private void readLine(PdfLines.Line line) {
        String text = line.text();
        String lower = text.toLowerCase();
        if (text.isEmpty() || isFooter(text)) {
            return;
        }

        // 1. Новый тематический план
        int planStart = text.indexOf("Тематический план");
        if (planStart >= 0) {
            finishSubject();
            title = new StringBuilder();
            hoursX = -1;
            if (lower.contains("учебной практики")) {
                titleKind = "УП"; // название практики будет на следующей строке ("ПМ.01 ...")
            } else if (lower.contains("производственной практики")) {
                titleKind = "ПП";
            } else {
                titleKind = "";
                // "... учебной дисциплины ОП.05 История дизайна" -> берём то, что после "дисциплины"/"модуля"
                title.append(afterWord(text, "дисциплины", "модуля"));
            }
            return;
        }

        // Конец планов: дальше идут условия реализации, литература и т.п.
        if (lower.contains("условия реализации")) {
            finishSubject();
            return;
        }

        if (title != null) {
            // 2. Шапка таблицы: заголовок закончился
            if (lower.startsWith("наименование") || lower.contains("часы") || lower.contains("количество")
                    || lower.contains("объем")) {
                startSubject();
                rememberHoursColumn(line);
            } else {
                // продолжение заголовка на следующей строке
                title.append(' ').append(text);
            }
            return;
        }
        if (semesters == null) {
            return; // не внутри плана
        }

        // Шапку таблицы могут повторить на следующей странице — там тоже видно колонку часов
        if (lower.startsWith("наименование") || lower.contains("часах") || lower.contains("часов")) {
            rememberHoursColumn(line);
            return;
        }

        // 3. Итоговые строки. Они стоят правее первой колонки
        //    (в первой колонке "Промежуточная защита..." или "итогового проекта" — это часть названия темы)
        String firstWord = line.words.get(0).text.toLowerCase().replace(":", "");
        boolean notFirstColumn = line.words.get(0).x >= contentX - COLUMN_MARGIN;
        if (firstWord.equals("итого") || firstWord.equals("всего")) {
            if (semesterTotal < 0) {
                semesterTotal = firstNumber(line); // первое "Итого" семестра — для проверки часов
            }
            if (lower.contains("семестр") || lower.startsWith("всего по")) {
                closeSemester();
            }
            topic = null;
            return;
        }
        if (notFirstColumn && (lower.startsWith("самостоятельн") || lower.startsWith("консультац")
                || lower.startsWith("экзамен") || lower.startsWith("промежуточн"))) {
            topic = null; // дальше не темы, а часы вне занятий
            return;
        }

        // 4. МДК внутри профессионального модуля = отдельный предмет журнала
        if (text.startsWith("МДК")) {
            finishSubject();
            title = new StringBuilder(withoutNumbersAtEnd(text));
            titleKind = "";
            startSubject();
            return;
        }

        // 5. Раздел
        if (text.startsWith("Раздел")) {
            section = withoutNumbersAtEnd(text);
            topic = null;
            return;
        }

        // 6. Строка темы. Сначала уточняем, где начинается колонка "Содержание":
        //    в каждой теме есть строка "Содержание учебного материала" / "Содержание практических занятий"
        PdfLines.Word content = findContentWord(line);
        if (content != null) {
            contentX = content.x;
        }

        String firstColumn = line.textBefore(contentX - COLUMN_MARGIN).trim();
        boolean hasTitle = topic != null && !topic.getTitle().isEmpty();
        if (isTopicStart(firstColumn)) {
            if (topic != null && !hasTitle) {
                topic.setTitle(firstColumn); // строка "Содержание" была выше названия (см. ниже)
            } else {
                newTopic(firstColumn);
            }
        } else if (content != null && (topic == null || topicHasContent)) {
            // Новая строка таблицы началась, а названия темы слева ещё нет:
            // название стоит по центру объединённой ячейки и появится строкой-другой ниже
            newTopic("");
        } else if (hasTitle && !firstColumn.isEmpty() && !firstColumn.matches("[\\d ]+")) {
            topic.setTitle(topic.getTitle() + " " + firstColumn); // название темы переносится на новую строку
        }

        if (topic == null) {
            return;
        }
        if (content != null) {
            topicHasContent = true;
        }

        // "В том числе практических занятий N" — часы практики (в соседней колонке)
        PdfLines.Word practiceWord = findPracticeWord(line);
        if (practiceWord != null) {
            PdfLines.Word number = firstNumberAfter(line, practiceWord);
            if (number != null) {
                practice.merge(topic, Integer.parseInt(number.text), Integer::sum);
            }
            return;
        }

        if (topicHoursFixed) {
            return;
        }

        // 7. Часы темы
        if (content != null) {
            // В строке "Содержание учебного материала" первое число справа = часы всей темы
            PdfLines.Word number = firstNumberAfter(line, content);
            if (number != null) {
                hoursX = number.center();
                topic.setHours(Integer.parseInt(number.text));
                topicHoursFixed = true;
                return;
            }
        }
        // Иначе (у практик) число стоит где-то среди строк темы — складываем числа в колонке часов
        topic.setHours(topic.getHours() + hoursInColumn(line));
    }

    private void newTopic(String title) {
        topic = new Topic(section, title, 0);
        topicHoursFixed = false;
        topicHasContent = false;
        semester.add(topic);
    }

    // ---------- Предметы и семестры ----------

    private void startSubject() {
        String name = title.toString().replaceAll("\\s+", " ").trim();
        if (!titleKind.isEmpty()) {
            name = practiceName(name, titleKind);
        }
        title = null;
        semesters = new ArrayList<>();
        semester = new ArrayList<>();
        topic = null;
        section = null;
        result.put(name, semesters);
    }

    private void closeSemester() {
        if (semesters != null && !semester.isEmpty()) {
            addPracticeIfNeeded();
            semesters.add(semester);
            semester = new ArrayList<>();
        }
        topic = null;
        practice.clear();
        semesterTotal = -1;
    }

    // Как считать часы темы, по планам бывает по-разному:
    //   английский: "Содержание 34", "В том числе практических 32" -> тема 34 (практика внутри);
    //   нейросети:  "Содержание 2",  "В том числе практических 4"  -> тема 6 (практика отдельно).
    // Считаем семестр обоими способами и берём тот, что ближе к строке "Итого".
    private void addPracticeIfNeeded() {
        if (practice.isEmpty() || semesterTotal < 0) {
            return;
        }
        int without = 0;
        int with = 0;
        for (Topic t : semester) {
            without += t.getHours();
            with += t.getHours() + practice.getOrDefault(t, 0);
        }
        if (Math.abs(with - semesterTotal) < Math.abs(without - semesterTotal)) {
            for (Topic t : semester) {
                t.setHours(t.getHours() + practice.getOrDefault(t, 0));
            }
        }
    }

    private void finishSubject() {
        closeSemester();
        // У модуля ПМ своих тем нет (они в МДК) — пустой предмет не оставляем
        result.values().removeIf(List::isEmpty);
        result.keySet().removeIf(name -> name.startsWith("ПМ"));
        semesters = null;
        title = null;
        topic = null;
    }

    // "ПМ.05 Медиа-дизайн" + "УП" -> "УП.05 Медиа-дизайн (Учебная практика)", как в расписании ФГОС
    static String practiceName(String pmTitle, String kind) {
        String name = pmTitle.replaceFirst("^ПМ", kind);
        return name + (kind.equals("УП") ? " (Учебная практика)" : " (Производственная практика)");
    }

    // ---------- Колонки ----------

    // Шапка: "Часы" / "Объем в часах" / "Количество часов" — примерно над колонкой часов.
    // Точное место потом уточнит первая строка "Содержание учебного материала N".
    private void rememberHoursColumn(PdfLines.Line line) {
        if (hoursX > 0) {
            return;
        }
        for (PdfLines.Word w : line.words) {
            String t = w.text.toLowerCase();
            if (t.startsWith("час") || t.startsWith("объем") || t.startsWith("количество")) {
                hoursX = w.center();
                return;
            }
        }
    }

    // Слово "Содержание", за которым идёт "учебного"/"практических" (начало колонки 2)
    private static PdfLines.Word findContentWord(PdfLines.Line line) {
        List<PdfLines.Word> words = line.words;
        for (int i = 0; i + 1 < words.size(); i++) {
            String next = words.get(i + 1).text.toLowerCase();
            if (words.get(i).text.equals("Содержание")
                    && (next.startsWith("учебного") || next.startsWith("практических"))) {
                return words.get(i);
            }
        }
        return null;
    }

    // Слово "В" из "В том числе практических занятий"
    private static PdfLines.Word findPracticeWord(PdfLines.Line line) {
        String text = line.text().toLowerCase();
        if (text.contains("в том числе практическ")) {
            for (PdfLines.Word w : line.words) {
                if (w.text.toLowerCase().startsWith("практическ")) {
                    return w;
                }
            }
        }
        return null;
    }

    // Первое число в строке (для "Итого 44")
    private static int firstNumber(PdfLines.Line line) {
        for (PdfLines.Word w : line.words) {
            if (w.isNumber()) {
                return Integer.parseInt(w.text);
            }
        }
        return -1;
    }

    // Первое число правее слов "Содержание учебного материала" (с заметным отступом)
    private static PdfLines.Word firstNumberAfter(PdfLines.Line line, PdfLines.Word content) {
        boolean after = false;
        float textEnd = content.xEnd;
        for (PdfLines.Word w : line.words) {
            if (w == content) {
                after = true;
                continue;
            }
            if (!after) {
                continue;
            }
            if (w.isNumber() && w.x - textEnd > 10) {
                return w;
            }
            if (!w.isNumber()) {
                textEnd = w.xEnd;
                if (w.x - content.xEnd > 200) {
                    return null; // дошли до колонки компетенций
                }
            }
        }
        return null;
    }

    // Сумма чисел строки, которые стоят в колонке часов
    private int hoursInColumn(PdfLines.Line line) {
        if (hoursX < 0) {
            return 0;
        }
        int sum = 0;
        for (PdfLines.Word w : line.words) {
            if (w.isNumber() && w.x > contentX && Math.abs(w.center() - hoursX) < HOURS_TOLERANCE) {
                sum += Integer.parseInt(w.text);
            }
        }
        return sum;
    }

    // ---------- Мелочи ----------

    // Начало темы: "Тема 1.1. ...", "1.1. Древние ...", "2. Основы ..."
    // (просто "1" — это строка с номерами колонок, не тема)
    static boolean isTopicStart(String firstColumn) {
        return firstColumn.startsWith("Тема")
                || firstColumn.matches("\\d+\\.\\d+.*")
                || firstColumn.matches("\\d+\\.\\s*[А-Яа-яA-Za-z].*");
    }

    // Подпись документа внизу каждой страницы
    private static boolean isFooter(String text) {
        return text.contains("ДОКУМЕНТ ПОДПИСАН") || text.contains("Сертификат")
                || text.startsWith("АНО ПО") || text.startsWith("Действует с");
    }

    // "МДК 01.01 Введение в UX/UI 42 30" -> "МДК 01.01 Введение в UX/UI"
    private static String withoutNumbersAtEnd(String text) {
        return text.replaceFirst("(\\s+\\d+)+$", "").trim();
    }

    // Текст после первого найденного слова: afterWord("... дисциплины ОП.05 История", "дисциплины") -> "ОП.05 История"
    private static String afterWord(String text, String... words) {
        for (String word : words) {
            int i = text.indexOf(word);
            if (i >= 0) {
                return text.substring(i + word.length()).trim();
            }
        }
        return text;
    }
}
