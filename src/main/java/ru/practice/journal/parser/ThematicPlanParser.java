package ru.practice.journal.parser;

import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTTcPr;
import ru.practice.journal.model.Subject;
import ru.practice.journal.model.Topic;
import ru.practice.journal.repository.SubjectRepository;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Чтение тематических планов (docx).
//
// В файле подряд идут предметы. У каждого предмета:
//   абзац  "Тематический план и содержание учебной дисциплины ОП.10 Численные методы"
//   таблица (иногда две) с колонками:
//     0 — наименование разделов и тем ("Тема 1. ...", "Раздел 2. ...")
//     1 — содержание ("Содержание учебного материала", "Практические занятия", ...)
//     2 — объём часов
//     3 — компетенции (нам не нужны)
// Объединённые по вертикали ячейки POI отдаёт пустыми, текст есть только в верхней.
//
// Как считаем часы темы (проверено на образце журнала):
//   - обычно складываем все числа из колонки часов в строках темы;
//   - если в строке написано ровно "Содержание" (так у МДК), то это уже сумма за всю тему,
//     её и берём, остальные строки темы не считаем;
//   - строки "итого", "всего", "консультации" и т.п. не считаем;
//   - если в плане два "итого" (два семестра, как у английского), берём темы после первого;
//   - если у темы часы пустые, потому что ячейка объединена со строкой раздела (физра),
//     берём часы раздела.
public class ThematicPlanParser {

    public static final String EXAM_PREPARATION = "Подготовка к экзамену";

    private static final String PLAN_TITLE = "Тематический план";
    private static final Pattern NUMBER = Pattern.compile("\\d+");

    private final SubjectRepository subjects;
    private final List<String> unmatchedSubjects = new ArrayList<>();

    public ThematicPlanParser(SubjectRepository subjects) {
        this.subjects = subjects;
    }

    // Читает файл. Ответ: название предмета по ФГОС -> список тем по порядку.
    // Если предмет не нашли в справочнике, ключом будет заголовок из файла.
    public Map<String, List<Topic>> parse(InputStream in) throws IOException {
        Map<String, List<Topic>> result = new LinkedHashMap<>();
        unmatchedSubjects.clear();

        try (XWPFDocument doc = OfficeFiles.openWord(in, "тематических планов")) {
            SubjectReader reader = null; // предмет, который сейчас читаем

            // Абзацы и таблицы идут вперемешку, поэтому берём их по порядку
            for (IBodyElement element : doc.getBodyElements()) {
                if (element instanceof XWPFParagraph) {
                    String text = ((XWPFParagraph) element).getText().trim();
                    if (text.startsWith(PLAN_TITLE)) {
                        // начался новый предмет
                        reader = new SubjectReader();
                        result.put(findSubject(text), reader.topics);
                    }
                } else if (element instanceof XWPFTable && reader != null) {
                    for (XWPFTableRow row : ((XWPFTable) element).getRows()) {
                        reader.readRow(row);
                    }
                }
            }
        }

        // Ни одного заголовка "Тематический план ..." — скорее всего, загрузили не тот файл
        if (result.isEmpty()) {
            throw new BadFileException("В файле тематических планов не найдено ни одного «Тематический план ...»");
        }

        return result;
    }

    // По заголовку "Тематический план ... ОГСЭ 04. Иностранный язык в ..." находит предмет.
    // Коды в планах пишут по-разному (ЕН.03 / ЕН003, ОГСЭ 04 / ОГСЭ.04),
    // поэтому сравниваем только название без кода.
    String findSubject(String title) {
        for (Subject s : subjects.findAll()) {
            String fgosName = s.getFgosName();
            String nameWithoutCode = fgosName.substring(fgosName.indexOf(' ') + 1);

            if (title.contains(nameWithoutCode)) {
                return fgosName;
            }
        }

        unmatchedSubjects.add(title);
        return title;
    }
    public List<String> getUnmatchedSubjects() {
        return new ArrayList<>(unmatchedSubjects);
    }

    // Разворачивает темы в список занятий длиной count (по 2 часа на занятие).
    // Тема на 4 часа = 2 занятия с одинаковым названием.
    // Если тем не хватило, остальные занятия = "Подготовка к экзамену".
    public static List<String> toLessons(List<Topic> topics, int count) {
        List<String> lessons = new ArrayList<>();

        for (Topic topic : topics) {
            for (int i = 0; i < topic.getHours() / 2; i++) {
                if (lessons.size() < count) {
                    lessons.add(topic.getTitle());
                }
            }
        }

        while (lessons.size() < count) {
            lessons.add(EXAM_PREPARATION);
        }

        return lessons;
    }

    // Читает строки таблиц одного предмета и собирает темы
    private static class SubjectReader {
        List<Topic> topics = new ArrayList<>();

        Topic current;            // тема, к которой сейчас прибавляем часы
        boolean currentFixed;     // часы темы уже известны ("Содержание" у МДК)
        String section;           // текущий раздел
        int sectionHours;         // часы раздела
        boolean semesterClosed;   // было "итого": следующая тема начинает новый семестр

        void readRow(XWPFTableRow row) {
            String name = clean(cellAt(row, 0));
            String content = clean(cellAt(row, 1));
            String hoursText = cellAt(row, 2);
            int hours = sumNumbers(hoursText);

            if (isTotal(name) || isTotal(content)) {
                if (name.toLowerCase().startsWith("итого") || content.toLowerCase().startsWith("итого")) {
                    semesterClosed = true;
                }
                return;
            }

            if (name.startsWith("Раздел")) {
                section = name;
                sectionHours = hours;
                return;
            }

            if (isTopicTitle(name)) {
                if (semesterClosed) {
                    topics.clear(); // темы прошлого семестра не нужны
                    semesterClosed = false;
                }
                current = new Topic(section, fixSpaces(name), 0);
                currentFixed = false;
                topics.add(current);

                if (hoursText.trim().isEmpty()) {
                    current.setHours(sectionHours); // ячейка часов объединена с разделом
                    return;
                }
            }

            if (current == null || currentFixed) {
                return;
            }

            if (content.equals("Содержание")) {
                current.setHours(hours); // у МДК здесь сумма за всю тему
                currentFixed = true;
            } else {
                current.setHours(current.getHours() + hours);
            }
        }
    }

    // Текст ячейки по номеру колонки в сетке таблицы.
    // Номер ячейки в строке может не совпадать с колонкой: ячейка "Раздел ..." занимает
    // две колонки (gridSpan = 2), тогда часы лежат во второй ячейке строки, а не в третьей.
    static String cellAt(XWPFTableRow row, int column) {
        int col = 0;
        for (XWPFTableCell cell : row.getTableCells()) {
            if (col == column) {
                return textOf(cell);
            }
            col += span(cell);
        }
        return "";
    }

    // Текст ячейки: абзацы через перенос строки
    // (cell.getText() склеивает абзацы без пробела: "Легкоатлетическаягимнастика")
    private static String textOf(XWPFTableCell cell) {
        StringBuilder text = new StringBuilder();
        for (XWPFParagraph p : cell.getParagraphs()) {
            text.append(p.getText()).append("\n");
        }
        return text.toString();
    }

    // Сколько колонок занимает ячейка
    private static int span(XWPFTableCell cell) {
        CTTcPr props = cell.getCTTc().getTcPr();
        if (props != null && props.getGridSpan() != null) {
            return props.getGridSpan().getVal().intValue();
        }
        return 1;
    }

    // Сумма всех чисел в ячейке: "4\n\n6" -> 10, "12" -> 12, "" -> 0
    static int sumNumbers(String text) {
        int sum = 0;
        Matcher m = NUMBER.matcher(text);
        while (m.find()) {
            sum += Integer.parseInt(m.group());
        }
        return sum;
    }

    // Строки с итогами и часами вне тем
    private static boolean isTotal(String text) {
        String t = text.toLowerCase();
        return t.startsWith("итого") || t.startsWith("всего")
                || t.startsWith("самостоятельная") || t.startsWith("консультац")
                || t.startsWith("промежуточная") || t.startsWith("дифференцированный");
    }

    // Название темы: есть буквы и это не шапка таблицы ("Наименование..." или "1 | 2 | 3")
    private static boolean isTopicTitle(String name) {
        return name.matches(".*[А-Яа-яA-Za-z].*") && !name.startsWith("Наименование");
    }

    // Переносы строк, двойные и неразрывные пробелы -> один пробел
    // (\\s в Java не видит неразрывный пробел \u00A0, поэтому меняем его отдельно)
    private static String clean(String text) {
        return text.replace('\u00A0', ' ').replaceAll("\\s+", " ").trim();
    }

    // "Тема 4.Перцептивная" -> "Тема 4. Перцептивная"
    private static String fixSpaces(String title) {
        // [0-9.]++ забирает номер целиком ("2.3."), дальше должна сразу идти буква
        return title.replaceFirst("^(Тема [0-9.]++)(?=[А-Яа-я])", "$1 ");
    }
}
