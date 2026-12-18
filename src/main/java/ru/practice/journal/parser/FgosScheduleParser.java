package ru.practice.journal.parser;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import ru.practice.journal.model.Subject;
import ru.practice.journal.model.SubjectSchedule;
import ru.practice.journal.repository.SubjectRepository;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Чтение расписания ФГОС (xlsx).
//
// Лист 1 "Уч планы": предметы и часы
//   A Предмет ФГОС ("ОП.10 Численные методы") | B всего часов (44) | C часов в неделю (формула) | D аттестация
//
// Лист "Расписание общее": одна строка = одна пара
//   A неделя | B день | C Дата | D Время | E Дисциплина | F Кабинет | G Преподаватель
//   Здесь предмет записан БЕЗ кода ("Численные методы"), а преподаватель только фамилией.
//   Пустые пары (нет дисциплины) и строки "осн алгоритм экз" / "... конс" пропускаем.
//
// Некоторые предметы в расписании названы иначе ("Физ-ра" вместо "ОГСЭ.05 Физическая культура").
// Такие пары названий берём из справочника предметов (SubjectRepository),
// который Валентина может поправить на странице teachers.html.
//
// Лист "Расписание общее" есть только для одной группы. Для остальных групп есть
// НЕДЕЛЬНАЯ СЕТКА (листы "Вариант ..." / "Расписание сеткой"): дни недели сверху вниз,
// кабинеты слева направо, в клетке "2Д/24-1 Психология общения (Курицына)".
// Если на сайте указана "Группа в расписании" (например, "2Д/24-1"), даты берём из сетки:
//   - находим все пары группы (день недели + верхняя/нижняя неделя, если так написано);
//   - начинаем с первой даты семестра (первая дата листа "Расписание общее")
//     и повторяем пары каждую неделю, пока не наберётся часы / 2 занятий.
public class FgosScheduleParser {

    private static final String FILE_NAME = "расписания ФГОС"; // для текста ошибок
    private static final String PLAN_SHEET = "Уч планы";
    private static final String SCHEDULE_SHEET = "Расписание общее";

    // Лист "Уч планы"
    private static final int PLAN_SUBJECT = 0;
    private static final int PLAN_HOURS = 1;
    private static final int PLAN_HOURS_PER_WEEK = 2;
    private static final int PLAN_CONTROL = 3; // D: форма аттестации ("экз 6ч + 2ч конс", "дифзачет", "контр")

    // Лист "Расписание общее"
    private static final int DATE = 2;
    private static final int SUBJECT = 4;
    private static final int TEACHER = 6;

    // Недельная сетка: в столбце B дни недели и время пар
    private static final int GRID_DAY = 1;
    private static final String[] DAYS = {"ПН", "ВТ", "СР", "ЧТ", "ПТ", "СБ"};

    // "2Д1-НН-9.24": 1) "2Д" — курс и буквы, 2) "1" — подгруппа, 3) "24" — год
    private static final Pattern GROUP_NAME = Pattern.compile("(\\d+\\D+?)(\\d+)-.*\\.(\\d+)");

    private final DataFormatter formatter = new DataFormatter();

    // Справочник предметов: из него узнаём, что "Физ-ра" = "ОГСЭ.05 Физическая культура"
    private final SubjectRepository subjectRepository;

    public FgosScheduleParser(SubjectRepository subjectRepository) {
        this.subjectRepository = subjectRepository;
    }

    // Файл с одной группой: первый блок учебного плана, даты из "Расписания общего"
    public List<SubjectSchedule> parse(InputStream in) throws IOException {
        return parse(in, new ArrayList<>(), null, null);
    }

    // Файл с несколькими группами.
    //   groupSubjects — предметы группы из успеваемости LXP: по ним выбираем блок учебного плана;
    //   group         — группа ФГОС ("2Д1-НН-9.24"): из неё получаем подпись в сетке ("2Д/24-1");
    //   scheduleGroup — подпись в сетке, если её ввели на сайте вручную (можно null).
    public List<SubjectSchedule> parse(InputStream in, List<String> groupSubjects,
                                       String group, String scheduleGroup) throws IOException {
        try (Workbook workbook = OfficeFiles.openExcel(in, FILE_NAME)) {
            // 1. Предметы и часы: выбираем блок учебного плана нашей группы
            List<SubjectSchedule> subjects = choosePlan(readPlans(workbook), groupSubjects);

            // 2. Даты занятий
            Sheet schedule = OfficeFiles.sheet(workbook, SCHEDULE_SHEET, FILE_NAME);
            if (scheduleGroup == null || scheduleGroup.isBlank()) {
                readCommonSchedule(schedule, subjects);
                // "Расписание общее" есть только у одной группы. Если по нему нашлись даты
                // меньше чем у половины предметов, значит это чужое расписание:
                // стираем даты и берём их из недельной сетки.
                if (group == null || subjectsWithDates(subjects) * 2 >= subjects.size()) {
                    return subjects;
                }
                clearDates(subjects);
                scheduleGroup = gridName(group);
            }
            readGrid(workbook, firstDate(schedule), scheduleGroup.trim(), subjects);
            return subjects;
        }
    }

    // Лист "Уч планы": один блок = одна группа.
    // Блок начинается с заголовка "2Д/24-2 (2 курс на базе 9) | 22 | часы" (слово "часы" в C),
    // дальше строки предметов: в B число часов.
    private List<List<SubjectSchedule>> readPlans(Workbook workbook) {
        List<List<SubjectSchedule>> plans = new ArrayList<>();
        List<SubjectSchedule> current = null;

        for (Row row : OfficeFiles.sheet(workbook, PLAN_SHEET, FILE_NAME)) {
            if (text(row, PLAN_HOURS_PER_WEEK).equals("часы")) {
                current = new ArrayList<>(); // начался блок новой группы
                plans.add(current);
            } else if (isNumber(row, PLAN_HOURS)) {
                if (current == null) { // предметы без заголовка — тоже блок
                    current = new ArrayList<>();
                    plans.add(current);
                }
                String name = text(row, PLAN_SUBJECT);
                int hours = (int) row.getCell(PLAN_HOURS).getNumericCellValue();
                SubjectSchedule subject = new SubjectSchedule(name, hours);
                subject.setControlForm(text(row, PLAN_CONTROL));
                current.add(subject);
            }
        }
        return plans;
    }

    // Блок, в котором больше всего предметов группы из успеваемости.
    // Если таких нет (или файл с одной группой) — первый блок.
    private List<SubjectSchedule> choosePlan(List<List<SubjectSchedule>> plans, List<String> groupSubjects) {
        if (plans.isEmpty()) {
            return new ArrayList<>();
        }
        List<SubjectSchedule> best = plans.get(0);
        int bestCount = 0;
        for (List<SubjectSchedule> plan : plans) {
            int count = 0;
            for (String subject : groupSubjects) {
                if (find(plan, subject.trim()) != null) {
                    count++;
                }
            }
            if (count > bestCount) {
                best = plan;
                bestCount = count;
            }
        }
        return best;
    }

    // Лист "Расписание общее": одна строка = одна пара с датой
    private void readCommonSchedule(Sheet schedule, List<SubjectSchedule> subjects) {
        for (Row row : schedule) {
            Cell dateCell = row.getCell(DATE);
            if (!isNumber(row, DATE) || !DateUtil.isCellDateFormatted(dateCell)) {
                continue; // нет даты: заголовок или пустая строка
            }

            SubjectSchedule subject = find(subjects, toFgosName(text(row, SUBJECT)));
            if (subject == null) {
                continue; // пустая пара, экзамен, консультация
            }

            LocalDate date = dateCell.getLocalDateTimeCellValue().toLocalDate();
            subject.addDate(date);
            if (subject.getTeacher() == null) {
                subject.setTeacher(text(row, TEACHER));
            }
        }
    }

    private int subjectsWithDates(List<SubjectSchedule> subjects) {
        int count = 0;
        for (SubjectSchedule s : subjects) {
            if (!s.getDates().isEmpty()) {
                count++;
            }
        }
        return count;
    }

    private void clearDates(List<SubjectSchedule> subjects) {
        for (SubjectSchedule s : subjects) {
            s.getDates().clear();
            s.setTeacher(null);
        }
    }

    // Как группа подписана в недельной сетке:
    // "2Д1-НН-9.24" -> "2Д/24-1" (курс и буквы / год - номер подгруппы).
    // Если имя группы другого вида — возвращаем как есть.
    public static String gridName(String group) {
        Matcher m = GROUP_NAME.matcher(group.trim());
        if (!m.matches()) {
            return group.trim();
        }
        return m.group(1) + "/" + m.group(3) + "-" + m.group(2);
    }

    // Одна пара в недельной сетке: день недели (0 = ПН) и какая неделя.
    // week: "все", "верхняя" (1-я, 3-я, 5-я... недели) или "нижняя" (2-я, 4-я...)
    private record Lesson(int day, String week) {
    }

    // Даты из недельной сетки для одной группы
    private void readGrid(Workbook workbook, LocalDate start, String group, List<SubjectSchedule> subjects) {
        Sheet grid = findGridSheet(workbook, group);

        // 1. Все пары группы за неделю, по каждому предмету
        Map<SubjectSchedule, List<Lesson>> lessons = new LinkedHashMap<>();
        int day = -1;
        for (Row row : grid) {
            String first = text(row, GRID_DAY);
            if (List.of(DAYS).contains(first)) {
                day = List.of(DAYS).indexOf(first); // начался новый день
                continue;
            }
            if (day == -1 || !first.contains(":")) {
                continue; // не строка пары (в ней время "8:30 - 10:00")
            }

            // Одна пара может стоять в нескольких кабинетах (английский по подгруппам).
            // Считаем её один раз: запоминаем, какие предметы уже нашли в этой строке.
            List<SubjectSchedule> foundInRow = new ArrayList<>();
            for (int column = GRID_DAY + 1; column < row.getLastCellNum(); column++) {
                // В одной клетке бывает две пары через пустую строку (верхняя и нижняя неделя)
                for (String part : text(row, column).split("\\n\\s*\\n")) {
                    if (!part.contains(group)) {
                        continue; // пара другой группы
                    }
                    SubjectSchedule subject = findInText(subjects, part);
                    if (subject == null || foundInRow.contains(subject)) {
                        continue;
                    }
                    foundInRow.add(subject);
                    lessons.computeIfAbsent(subject, s -> new ArrayList<>()).add(new Lesson(day, weekOf(part)));
                    if (subject.getTeacher() == null) {
                        subject.setTeacher(teacherOf(part));
                    }
                }
            }
        }

        // 2. Повторяем пары каждую неделю, пока не наберём часы / 2 занятий
        for (SubjectSchedule subject : lessons.keySet()) {
            List<Lesson> week = lessons.get(subject);
            int needed = subject.getPlannedLessons();
            for (int weekNumber = 0; weekNumber < 60 && subject.getDates().size() < needed; weekNumber++) {
                boolean upper = weekNumber % 2 == 0; // первая неделя семестра — верхняя
                for (Lesson lesson : week) {
                    boolean thisWeek = lesson.week().equals("все")
                            || (lesson.week().equals("верхняя") == upper);
                    if (thisWeek && subject.getDates().size() < needed) {
                        subject.addDate(start.plusWeeks(weekNumber).plusDays(lesson.day()));
                    }
                }
            }
        }
    }

    // Лист с недельной сеткой: первый лист (кроме "Уч планы" и "Расписание общее"),
    // где встречается наша группа
    private Sheet findGridSheet(Workbook workbook, String group) {
        for (Sheet sheet : workbook) {
            String name = sheet.getSheetName();
            if (name.equals(PLAN_SHEET) || name.equals(SCHEDULE_SHEET)) {
                continue;
            }
            for (Row row : sheet) {
                for (Cell cell : row) {
                    if (formatter.formatCellValue(cell).contains(group)) {
                        return sheet;
                    }
                }
            }
        }
        throw new BadFileException("В файле " + FILE_NAME + " нет недельной сетки с группой «" + group
                + "». Укажите на сайте, как группа подписана в расписании");
    }

    // Начало семестра = первая дата на листе "Расписание общее"
    private LocalDate firstDate(Sheet schedule) {
        for (Row row : schedule) {
            Cell cell = row.getCell(DATE);
            if (isNumber(row, DATE) && DateUtil.isCellDateFormatted(cell)) {
                LocalDate date = cell.getLocalDateTimeCellValue().toLocalDate();
                return date.minusDays(date.getDayOfWeek().getValue() - 1); // понедельник той недели
            }
        }
        throw new BadFileException("В файле " + FILE_NAME + " на листе «" + SCHEDULE_SHEET
                + "» нет ни одной даты: не знаем, когда начинается семестр");
    }

    // Какой предмет упомянут в тексте пары: ищем название без кода
    // ("Психология общения") или второе название из справочника ("Физкультура")
    private SubjectSchedule findInText(List<SubjectSchedule> subjects, String text) {
        String lower = text.toLowerCase();
        for (SubjectSchedule s : subjects) {
            if (lower.contains(withoutCode(s.getSubject()).toLowerCase())) {
                return s;
            }
            for (Subject other : subjectRepository.findAll()) {
                if (other.getFgosName().equals(s.getSubject()) && other.getOtherName() != null
                        && lower.contains(other.getOtherName().toLowerCase())) {
                    return s;
                }
            }
        }
        return null;
    }

    // "...\nВЕРХНЯЯ" -> "верхняя", "...\nНИЖНЯЯ" -> "нижняя", иначе "все"
    private String weekOf(String text) {
        String upper = text.toUpperCase();
        if (upper.contains("ВЕРХН")) {
            return "верхняя";
        }
        if (upper.contains("НИЖН")) {
            return "нижняя";
        }
        return "все";
    }

    // "2Д/24-1 Психология общения (Курицына)" -> "Курицына"
    private String teacherOf(String text) {
        int open = text.lastIndexOf('(');
        int close = text.lastIndexOf(')');
        if (open == -1 || close < open) {
            return null;
        }
        return text.substring(open + 1, close).trim();
    }

    // Ищет предмет по названию. Подходит и полное название с кодом
    // ("ОП.10 Численные методы", как в academic_performance),
    // и короткое без кода ("Численные методы", как в расписании).
    // Если не нашли, возвращает null.
    public static SubjectSchedule find(List<SubjectSchedule> subjects, String name) {
        for (SubjectSchedule s : subjects) {
            if (s.getSubject().equals(name) || withoutCode(s.getSubject()).equals(name)) {
                return s;
            }
        }
        return null;
    }

    // Название из расписания -> название по ФГОС из справочника.
    // Если в справочнике такого названия нет, оставляем как было.
    private String toFgosName(String name) {
        String fgosName = subjectRepository.findFgosName(name);
        if (fgosName == null) {
            return name;
        }
        return fgosName;
    }

    // "ОП.10 Численные методы" -> "Численные методы" (убираем всё до первого пробела)
    private static String withoutCode(String subject) {
        return subject.substring(subject.indexOf(' ') + 1).trim();
    }

    private boolean isNumber(Row row, int column) {
        Cell cell = row.getCell(column);
        return cell != null && cell.getCellType() == CellType.NUMERIC;
    }

    // Текст клетки без пробелов по краям ("" если клетки нет)
    private String text(Row row, int column) {
        Cell cell = row.getCell(column);
        if (cell == null) {
            return "";
        }
        return formatter.formatCellValue(cell).trim();
    }
}
