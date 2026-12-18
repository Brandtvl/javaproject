package ru.practice.journal.excel;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.WorkbookUtil;
import org.apache.poi.xssf.usermodel.XSSFRichTextString;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import ru.practice.journal.model.AcademicPerformance;
import ru.practice.journal.model.Student;
import ru.practice.journal.model.SubjectSchedule;
import ru.practice.journal.model.Topic;
import ru.practice.journal.parser.AcademicPerformanceParser;
import ru.practice.journal.parser.ContingentParser;
import ru.practice.journal.parser.FgosScheduleParser;
import ru.practice.journal.parser.ThematicPlanParser;
import ru.practice.journal.repository.PlanRepository;
import ru.practice.journal.repository.SubjectRepository;
import ru.practice.journal.repository.TeacherRepository;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

// Сборка журнала группы в Excel (один файл на курс).
//
// На каждый предмет два листа:
//   "Ж <предмет>" — журнал посещаемости: студенты × даты занятий, экзамен и итоговая оценка;
//   "<предмет>"   — учёт учебных занятий: дата, тема, часы.
//
// Как пользоваться:
//   byte[] xlsx = new JournalGenerator(subjects, teachers)
//           .generate(contingent, thematicPlan, schedule, academicPerformance, "2Р1-НН-9.24");
public class JournalGenerator {

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    // Номера столбцов листа посещаемости (A = 0)
    private static final int NUMBER_COLUMN = 1;    // B: № п/п
    private static final int FIO_COLUMN = 2;       // C: ФИО
    private static final int FIRST_DATE_COLUMN = 3; // D: первая дата

    // Сколько текущих оценок ставим студенту по предмету (как в образце: около 5)
    private static final int CURRENT_GRADES = 5;

    // Заголовок столбца аттестации. Нужную форму подчёркиваем
    private static final String CONTROL_HEADER = "Экзамен / Зачет / Контрольная работа";

    private final SubjectRepository subjects;
    private final TeacherRepository teachers;

    public JournalGenerator(SubjectRepository subjects, TeacherRepository teachers) {
        this.subjects = subjects;
        this.teachers = teachers;
    }

    // Главный метод: принимает 4 файла, возвращает готовый xlsx в виде байтов
    // (байты можно сохранить в файл или отдать в ответе API).
    public byte[] generate(
            InputStream contingent,
            InputStream thematicPlan,
            InputStream schedule,
            InputStream academicPerformance,
            String group
    ) throws IOException {
        return generateWithWarnings(
                contingent, thematicPlan, schedule, academicPerformance, group
        ).getXlsx();
    }

    public JournalGenerationResult generateWithWarnings(
            InputStream contingent,
            InputStream thematicPlan,
            InputStream schedule,
            InputStream academicPerformance,
            String group
    ) throws IOException {
        return generateWithWarnings(contingent, thematicPlan, schedule, academicPerformance, group, null);
    }

    // scheduleGroup — как группа подписана в недельной сетке расписания ("2Д/24-1").
    // Пусто — даты из листа "Расписание общее" (так было для 2Р1-НН-9.24).
    public JournalGenerationResult generateWithWarnings(
            InputStream contingent,
            InputStream thematicPlan,
            InputStream schedule,
            InputStream academicPerformance,
            String group,
            String scheduleGroup
    ) throws IOException {
        return generateWithWarnings(contingent, thematicPlan, schedule, academicPerformance,
                group, scheduleGroup, PlanRepository.empty());
    }

    // pdfPlans — тематические планы из загруженных PDF (их может быть много, на каждый курс свои).
    // thematicPlan — файл .docx с планами, может быть null.
    public JournalGenerationResult generateWithWarnings(
            InputStream contingent,
            InputStream thematicPlan,
            InputStream schedule,
            InputStream academicPerformance,
            String group,
            String scheduleGroup,
            PlanRepository pdfPlans
    ) throws IOException {
        // 1. Читаем все 4 файла готовыми парсерами
        List<Student> students = new ContingentParser().parse(contingent, group);
        if (students.isEmpty()) {
            // Скорее всего группу ввели с ошибкой
            throw new JournalException("В файле контингента нет студентов группы " + group);
        }
        AcademicPerformance performance = new AcademicPerformanceParser(subjects).parse(academicPerformance, group);
        // В расписании может быть несколько групп: нужный блок учебного плана
        // выбираем по предметам группы из успеваемости
        List<SubjectSchedule> schedules = new FgosScheduleParser(subjects)
                .parse(schedule, performance.getSubjects(), group, scheduleGroup);

        // Тематические планы: загруженные PDF (pdfPlans) и/или .docx.
        // Если предмет есть в docx, его темы важнее.
        Map<String, List<Topic>> plans = new HashMap<>();
        List<String> unmatched = new ArrayList<>(); // заголовки из docx, не подошедшие ни к одному предмету
        if (thematicPlan != null) {
            ThematicPlanParser thematicParser = new ThematicPlanParser(subjects);
            thematicParser.parse(thematicPlan);
            unmatched = thematicParser.getUnmatchedSubjects();

            // В файле тематических планов могут быть разделы разных групп.
            // Берём раздел, где нашлось больше всего предметов нашей группы.
            plans = chooseSection(thematicParser.getSections(), schedules);
            unmatched.retainAll(plans.keySet()); // предупреждаем только про раздел нашей группы
        }

        // Приказы студентов по порядку: у студента в журнале будет только номер,
        // а сами приказы выписываем внизу листа
        List<Student> withOrders = studentsWithOrders(students);

        // 2. Собираем книгу: по два листа на каждый предмет
        try (Workbook workbook = new XSSFWorkbook()) {
            Styles styles = new Styles(workbook);

            // Предметы идут в порядке учебного плана (как в образце журнала).
            // Предмет без дат в расписании пропускаем: журнал по нему вести нечем.
            for (SubjectSchedule subjectSchedule : schedules) {
                String subject = subjectSchedule.getSubject(); // название по ФГОС
                if (subjectSchedule.getDates().isEmpty()) {
                    continue;
                }

                List<LocalDate> dates = subjectSchedule.getDates();

                // На листе учёта занятий строк столько, сколько занятий по ФГОС (часы / 2).
                // Если в расписании дат больше (обычно последняя — день экзамена),
                // лишние даты остаются только в журнале посещаемости — как в образце.
                int lessonCount = Math.min(dates.size(), subjectSchedule.getPlannedLessons());
                if (lessonCount == 0) {
                    lessonCount = dates.size(); // часов в плане нет — берём все даты
                }
                List<LocalDate> lessonDates = dates.subList(0, lessonCount);

                List<Topic> topics = topicsFor(plans, subject, unmatched);
                if (topics.isEmpty()) {
                    // В docx нет — берём из PDF (семестр подбирается по часам ФГОС)
                    topics = pdfPlans.find(subject, subjectSchedule.getTotalHours());
                }
                List<String> lessons = ThematicPlanParser.toLessons(topics, lessonCount);

                // ФИО с инициалами из справочника; если там нет — фамилия из расписания
                String teacher = teachers.findFioBySubject(subject);
                if (teacher == null || teacher.isEmpty()) {
                    teacher = subjectSchedule.getTeacher();
                }

                Sheet attendance = workbook.createSheet(sheetName(workbook, "Ж " + subject));
                fillAttendance(attendance, styles, subjectSchedule, performance.getGroup(), teacher,
                        lessonCount, students, withOrders, performance);

                Sheet lessonsSheet = workbook.createSheet(sheetName(workbook, subject));
                fillLessons(lessonsSheet, styles, subject, performance.getGroup(), teacher, lessonDates, lessons);
            }

            // 3. Превращаем книгу в байты
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            workbook.write(out);
            return new JournalGenerationResult(
                    out.toByteArray(),
                    unmatched
            );
        }
    }

    // Раздел тематических планов, в котором больше всего предметов из расписания группы
    private Map<String, List<Topic>> chooseSection(List<Map<String, List<Topic>>> sections,
                                                   List<SubjectSchedule> schedules) {
        Map<String, List<Topic>> best = sections.get(0);
        int bestCount = -1;
        for (Map<String, List<Topic>> section : sections) {
            int count = 0;
            for (SubjectSchedule s : schedules) {
                if (!topicsFor(section, s.getSubject(), new ArrayList<>()).isEmpty()) {
                    count++;
                }
            }
            if (count > bestCount) {
                best = section;
                bestCount = count;
            }
        }
        return best;
    }

    // Темы предмета из тематических планов.
    // Сначала ищем по названию ФГОС (так их кладёт парсер для предметов из справочника).
    // Если предмета нет в справочнике, ключом в plans стоит весь заголовок
    // "Тематический план ... ОП.05 История дизайна" — тогда ищем заголовок с названием предмета.
    // Найденный заголовок убираем из списка "не подошли".
    private List<Topic> topicsFor(Map<String, List<Topic>> plans, String subject, List<String> unmatched) {
        if (plans.containsKey(subject)) {
            return plans.get(subject);
        }
        String nameWithoutCode = subject.substring(subject.indexOf(' ') + 1).trim();
        for (String title : plans.keySet()) {
            if (title.contains(nameWithoutCode)) {
                unmatched.remove(title);
                return plans.get(title);
            }
        }
        return new ArrayList<>();
    }

    // Лист "Журнал посещаемости"
    private void fillAttendance(Sheet sheet, Styles styles, SubjectSchedule schedule, String group, String teacher,
                                int lessonCount, List<Student> students, List<Student> withOrders,
                                AcademicPerformance performance) {
        String subject = schedule.getSubject();
        List<LocalDate> dates = schedule.getDates();
        int examColumn = FIRST_DATE_COLUMN + dates.size(); // после всех дат
        int finalColumn = examColumn + 1;

        // Шапка
        setText(sheet, 1, NUMBER_COLUMN, "ЖУРНАЛ УЧЕТА ПОСЕЩАЕМОСТИ И УЧЕБНЫХ ЗАНЯТИЙ", styles.title);
        setText(sheet, 3, FIO_COLUMN, "Группа", styles.bold);
        setText(sheet, 3, FIRST_DATE_COLUMN, group, null);
        setText(sheet, 4, FIO_COLUMN, "Наименование программы", styles.bold);
        setText(sheet, 4, FIRST_DATE_COLUMN, subject, null);
        setText(sheet, 6, FIO_COLUMN, "Преподаватель", styles.bold);
        setText(sheet, 6, FIRST_DATE_COLUMN, teacher, null);

        // Заголовок таблицы: строка 9 — "Дата проведения занятия", строка 10 — сами даты
        for (int i = 0; i < dates.size(); i++) {
            cell(sheet, 8, FIRST_DATE_COLUMN + i).setCellStyle(styles.header); // рамка над всеми датами
        }
        setText(sheet, 8, FIRST_DATE_COLUMN, "Дата проведения занятия", styles.header);
        if (dates.size() > 1) {
            sheet.addMergedRegion(new CellRangeAddress(8, 8, FIRST_DATE_COLUMN, examColumn - 1));
        }
        setText(sheet, 9, NUMBER_COLUMN, "№ п/п", styles.header);
        setText(sheet, 9, FIO_COLUMN, "Фамилия Имя Отчество\n(полностью)", styles.header);
        for (int i = 0; i < dates.size(); i++) {
            Cell cell = cell(sheet, 9, FIRST_DATE_COLUMN + i);
            cell.setCellValue(dates.get(i));
            cell.setCellStyle(styles.date);
        }
        Cell control = cell(sheet, 9, examColumn);
        control.setCellValue(controlHeader(schedule.getControlForm(), styles));
        control.setCellStyle(styles.header);
        setText(sheet, 9, finalColumn, "Итоговая оценка", styles.header);
        sheet.getRow(9).setHeightInPoints(75); // даты повёрнуты, нужна высокая строка

        // Строки студентов
        int rowNumber = 10;
        for (int s = 0; s < students.size(); s++) {
            Student student = students.get(s);

            Cell number = cell(sheet, rowNumber, NUMBER_COLUMN);
            number.setCellValue(s + 1);
            number.setCellStyle(styles.cell);

            setText(sheet, rowNumber, FIO_COLUMN, fioWithOrder(student, withOrders), styles.cell);

            // Серые клетки — дни, когда студента в группе нет:
            //   ушёл (перевод, отчисление, академ) — серые начиная с даты приказа;
            //   пришёл (зачисление) — серые ДО даты приказа.
            boolean hasDate = student.hasOrder() && student.getOrderDate() != null;
            boolean enrolled = "зачисление".equals(student.getOrderType());
            List<Integer> freeDays = new ArrayList<>(); // номера занятий, где студент в группе
            for (int i = 0; i < dates.size(); i++) {
                boolean gray = false;
                if (hasDate && enrolled) {
                    gray = dates.get(i).isBefore(student.getOrderDate());
                } else if (hasDate) {
                    gray = !dates.get(i).isBefore(student.getOrderDate());
                }
                cell(sheet, rowNumber, FIRST_DATE_COLUMN + i).setCellStyle(gray ? styles.gray : styles.cell);
                if (!gray && i < lessonCount) {
                    freeDays.add(i); // день экзамена (даты после lessonCount) не берём
                }
            }

            // Итоговая = оценка за экзамен из academic_performance.
            Integer grade = performance.getExamGrade(student.getFio(), subject);

            // Текущие оценки: в случайные дни, среднее = итоговой.
            // Ставим и тем, кто потом ушёл, — но только в дни, когда студент был в группе.
            if (grade != null) {
                Random random = new Random((student.getFio() + subject).hashCode());
                Collections.shuffle(freeDays, random);
                int count = Math.min(CURRENT_GRADES, freeDays.size());
                List<Integer> marks = currentGrades(grade, count, random);
                for (int k = 0; k < count; k++) {
                    cell(sheet, rowNumber, FIRST_DATE_COLUMN + freeDays.get(k)).setCellValue(marks.get(k));
                }
            }

            // Если студент ушёл до экзамена (приказ раньше последнего занятия), экзамен и итоговая пустые.
            // Зачисленный студент никуда не ушёл — ему оценку ставим как всем.
            LocalDate lastDate = dates.get(dates.size() - 1);
            boolean leftBeforeExam = hasDate && !enrolled
                    && !student.getOrderDate().isAfter(lastDate);
            Cell exam = cell(sheet, rowNumber, examColumn);
            Cell total = cell(sheet, rowNumber, finalColumn);
            exam.setCellStyle(styles.cell);
            total.setCellStyle(styles.cell);
            if (!leftBeforeExam) {
                if (grade == null || grade == 2) {
                    // Оценки нет или "2" — студент не аттестован
                    exam.setCellValue("н/а");
                    total.setCellValue("н/а");
                } else {
                    exam.setCellValue(grade);
                    total.setCellValue(grade);
                }
            }

            rowNumber++;
        }

        setText(sheet, rowNumber + 2, FIO_COLUMN, "Подпись педагога", null);

        // Под таблицей — список приказов: "1 | Приказ о переводе № ... от ..."
        rowNumber += 4;
        for (int i = 0; i < withOrders.size(); i++) {
            Cell number = cell(sheet, rowNumber, NUMBER_COLUMN);
            number.setCellValue(i + 1);
            setText(sheet, rowNumber, FIO_COLUMN, orderText(withOrders.get(i)), null);
            rowNumber++;
        }

        // Ширина столбцов (в 1/256 символа)
        sheet.setColumnWidth(0, 3 * 256);
        sheet.setColumnWidth(NUMBER_COLUMN, 6 * 256);
        sheet.setColumnWidth(FIO_COLUMN, 45 * 256);
        for (int i = 0; i < dates.size(); i++) {
            sheet.setColumnWidth(FIRST_DATE_COLUMN + i, 4 * 256);
        }
        sheet.setColumnWidth(examColumn, 11 * 256);
        sheet.setColumnWidth(finalColumn, 11 * 256);
    }

    // Лист "Учёт учебных занятий"
    private void fillLessons(Sheet sheet, Styles styles, String subject, String group, String teacher,
                             List<LocalDate> dates, List<String> lessons) {
        setText(sheet, 1, 2, "УЧЕТ УЧЕБНЫХ ЗАНЯТИЙ", styles.title);
        setText(sheet, 3, 1, "Дисциплина", styles.bold);
        setText(sheet, 3, 2, subject, null);
        setText(sheet, 4, 1, "Группа", styles.bold);
        setText(sheet, 4, 2, group, null);
        setText(sheet, 5, 1, "Преподаватель", styles.bold);
        setText(sheet, 5, 2, teacher, null);

        setText(sheet, 7, 1, "Дата проведения занятия", styles.header);
        setText(sheet, 7, 2, "Наименование темы занятия", styles.header);
        setText(sheet, 7, 3, "Кол-во учебных часов", styles.header);

        // Одна строка = одно занятие (2 часа)
        int rowNumber = 8;
        for (int i = 0; i < dates.size(); i++) {
            Cell date = cell(sheet, rowNumber, 1);
            date.setCellValue(dates.get(i));
            date.setCellStyle(styles.dateFlat);

            setText(sheet, rowNumber, 2, lessons.get(i), styles.cell);

            Cell hours = cell(sheet, rowNumber, 3);
            hours.setCellValue(2);
            hours.setCellStyle(styles.cell);
            rowNumber++;
        }

        // Итого часов — формулой, как в образце (Excel посчитает сам)
        setText(sheet, rowNumber, 2, "Всего кол-во часов:", styles.bold);
        Cell sum = cell(sheet, rowNumber, 3);
        sum.setCellFormula("SUM(D9:D" + rowNumber + ")");
        sum.setCellStyle(styles.bold);
        // Сразу считаем формулу и сохраняем ответ в файле. Без этого программы,
        // которые сами формулы не считают (просмотр в браузере, телефоне), показывают пустую клетку.
        sheet.getWorkbook().getCreationHelper().createFormulaEvaluator().evaluateFormulaCell(sum);

        setText(sheet, rowNumber + 3, 1, "Подпись педагога", null);
        setText(sheet, rowNumber + 3, 3, teacher, null);

        sheet.setColumnWidth(1, 16 * 256);
        sheet.setColumnWidth(2, 60 * 256);
        sheet.setColumnWidth(3, 11 * 256);
    }

    // Текущие оценки, у которых среднее ровно grade.
    // Все оценки = grade, но для 3 и 4 одну пару заменяем на (grade-1) и (grade+1):
    // 4, 4, 3, 5, 4 -> среднее 4. Порядок перемешиваем.
    static List<Integer> currentGrades(int grade, int count, Random random) {
        List<Integer> marks = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            marks.add(grade);
        }
        if (count >= 2 && grade >= 3 && grade <= 4) {
            marks.set(0, grade - 1);
            marks.set(1, grade + 1);
        }
        Collections.shuffle(marks, random);
        return marks;
    }

    // Студенты с приказами по порядку дат (одинаковая дата — по номеру приказа).
    // Номер в этом списке + 1 = номер приказа в журнале.
    static List<Student> studentsWithOrders(List<Student> students) {
        List<Student> result = new ArrayList<>();
        for (Student s : students) {
            if (s.hasOrder()) {
                result.add(s);
            }
        }
        result.sort(Comparator
                .comparing(Student::getOrderDate, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(Student::getOrderNumber, Comparator.nullsLast(Comparator.naturalOrder())));
        return result;
    }

    // "Верещагин Пантелеймон Прокофьевич" + номер приказа из списка внизу листа:
    // "Верещагин Пантелеймон Прокофьевич 1"
    static String fioWithOrder(Student student, List<Student> withOrders) {
        int index = withOrders.indexOf(student);
        if (index == -1) {
            return student.getFio();
        }
        return student.getFio() + " " + (index + 1);
    }

    // Текст приказа для списка внизу: "Приказ о переводе № 202604/01/2-ФНН от 01.04.2026"
    static String orderText(Student student) {
        String text = switch (student.getOrderType()) {
            case "перевод" -> "Приказ о переводе";
            case "отчисление" -> "Приказ об отчислении";
            case "академический отпуск" -> "Приказ об уходе в академический отпуск";
            case "зачисление" -> "Приказ о зачислении";
            default -> "Приказ (" + student.getOrderType() + ")";
        };
        if (student.getOrderNumber() != null) {
            text += " № " + student.getOrderNumber();
        }
        if (student.getOrderDate() != null) {
            text += " от " + student.getOrderDate().format(DATE_FORMAT);
        }
        return text;
    }

    // Заголовок "Экзамен / Зачет / Контрольная работа", в котором подчёркнута
    // форма аттестации из листа "Уч планы": "экз ..." -> Экзамен, "дифзачет" -> Зачет,
    // "контр" -> Контрольная работа. Если форма не указана — ничего не подчёркиваем.
    private static XSSFRichTextString controlHeader(String controlForm, Styles styles) {
        XSSFRichTextString text = new XSSFRichTextString(CONTROL_HEADER);
        String form = controlForm.toLowerCase();
        String word = null;
        if (form.startsWith("экз")) {
            word = "Экзамен";
        } else if (form.contains("зач")) {
            word = "Зачет";
        } else if (form.contains("контр")) {
            word = "Контрольная работа";
        }
        if (word != null) {
            int start = CONTROL_HEADER.indexOf(word);
            text.applyFont(start, start + word.length(), styles.underlineFont);
        }
        return text;
    }

    // Имя листа в Excel: не длиннее 31 символа и без символов \ / ? * [ ] :
    // WorkbookUtil.createSafeSheetName заменяет плохие символы и обрезает до 31.
    // Если такое имя уже занято, обрезаем ещё и добавляем номер: "... 2".
    static String sheetName(Workbook workbook, String name) {
        String safe = WorkbookUtil.createSafeSheetName(name);
        int n = 2;
        while (workbook.getSheet(safe) != null) {
            String suffix = " " + n;
            safe = WorkbookUtil.createSafeSheetName(name).substring(0, 31 - suffix.length()).trim() + suffix;
            n++;
        }
        return safe;
    }

    // Клетка по номеру строки и столбца (создаёт строку и клетку, если их ещё нет)
    private static Cell cell(Sheet sheet, int rowNumber, int column) {
        Row row = sheet.getRow(rowNumber);
        if (row == null) {
            row = sheet.createRow(rowNumber);
        }
        Cell cell = row.getCell(column);
        if (cell == null) {
            cell = row.createCell(column);
        }
        return cell;
    }

    private static void setText(Sheet sheet, int rowNumber, int column, String text, CellStyle style) {
        Cell cell = cell(sheet, rowNumber, column);
        cell.setCellValue(text);
        if (style != null) {
            cell.setCellStyle(style);
        }
    }

    // Все оформления (стили) клеток. Создаём один раз на книгу:
    // у Excel есть ограничение на число стилей в файле.
    private static class Styles {
        CellStyle title;    // крупный жирный заголовок
        CellStyle bold;     // жирный текст
        CellStyle header;   // заголовок таблицы: жирный, рамка, по центру, перенос строк
        CellStyle cell;     // обычная клетка таблицы с рамкой
        CellStyle gray;     // клетка после даты приказа
        CellStyle date;     // дата в шапке журнала (повёрнута вертикально)
        CellStyle dateFlat; // дата на листе учёта занятий
        Font underlineFont; // жирный подчёркнутый — для формы аттестации

        Styles(Workbook workbook) {
            Font boldFont = workbook.createFont();
            boldFont.setBold(true);

            underlineFont = workbook.createFont();
            underlineFont.setBold(true);
            underlineFont.setUnderline(Font.U_SINGLE);

            Font titleFont = workbook.createFont();
            titleFont.setBold(true);
            titleFont.setFontHeightInPoints((short) 14);

            title = workbook.createCellStyle();
            title.setFont(titleFont);

            bold = workbook.createCellStyle();
            bold.setFont(boldFont);

            cell = workbook.createCellStyle();
            addBorders(cell);
            cell.setWrapText(true);
            cell.setVerticalAlignment(VerticalAlignment.CENTER);

            header = workbook.createCellStyle();
            header.cloneStyleFrom(cell);
            header.setFont(boldFont);
            header.setAlignment(HorizontalAlignment.CENTER);

            gray = workbook.createCellStyle();
            gray.cloneStyleFrom(cell);
            gray.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            gray.setFillPattern(FillPatternType.SOLID_FOREGROUND);

            short dateFormat = workbook.createDataFormat().getFormat("dd.mm.yyyy");

            date = workbook.createCellStyle();
            date.cloneStyleFrom(cell);
            date.setDataFormat(dateFormat);
            date.setRotation((short) 90);
            date.setAlignment(HorizontalAlignment.CENTER);

            dateFlat = workbook.createCellStyle();
            dateFlat.cloneStyleFrom(cell);
            dateFlat.setDataFormat(dateFormat);
            dateFlat.setAlignment(HorizontalAlignment.CENTER);
        }

        private static void addBorders(CellStyle style) {
            style.setBorderTop(BorderStyle.THIN);
            style.setBorderBottom(BorderStyle.THIN);
            style.setBorderLeft(BorderStyle.THIN);
            style.setBorderRight(BorderStyle.THIN);
        }
    }
}
