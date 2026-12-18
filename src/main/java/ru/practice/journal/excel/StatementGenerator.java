package ru.practice.journal.excel;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import ru.practice.journal.model.AcademicPerformance;
import ru.practice.journal.model.GroupInfo;
import ru.practice.journal.model.Specialty;
import ru.practice.journal.model.Student;
import ru.practice.journal.model.SubjectSchedule;
import ru.practice.journal.parser.AcademicPerformanceParser;
import ru.practice.journal.parser.ContingentParser;
import ru.practice.journal.parser.FgosScheduleParser;
import ru.practice.journal.repository.SpecialtyRepository;
import ru.practice.journal.repository.SubjectRepository;
import ru.practice.journal.repository.TeacherRepository;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

// Зачётно-экзаменационные ведомости группы в Excel (по образцу Валентины).
//
// Первый лист "Сводная ведомость": все студенты × все предметы, предметы сгруппированы
// по форме аттестации, внизу рейтинг, успеваемость и качество — формулами.
// Дальше по листу на предмет: студенты, оценка, успеваемость и качество — тоже формулами.
//
// Откуда что берём:
//   семестр, учебный год, курс   — первые строки контингента ("2 семестр 25-26", "2 курс");
//   студенты и приказы           — контингент;
//   предметы и форма аттестации  — расписание ФГОС, лист "Уч планы" (столбец D);
//   дата проведения              — последняя пара предмета в расписании;
//   преподаватель                — справочник преподавателей (как в журнале);
//   оценка                       — итоговая из выгрузки LXP; 2 или нет оценки -> "н/а";
//   специальность, квалификация  — справочник специальностей по букве группы (в файлах её нет).
//
// Как пользоваться:
//   byte[] xlsx = new StatementGenerator(subjects, teachers, specialties)
//           .generate(contingent, schedule, academicPerformance, "2Р1-НН-9.24", null, "2025-2026");
public class StatementGenerator {

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    static final String ORGANIZATION = "Автономная некоммерческая организация профессионального образования\n"
            + "«Академия информационных технологий «Информационно-технологический хаб (центр) Нижний Новгород»\n"
            + "603105, г. Нижний Новгород, ул. Ванеева, д. 18/21\n"
            + "ОГРН: 1245200016742, ИНН: 5262395732";
    static final String DIRECTOR = "Умилина Г.В.";

    // Группы предметов в сводной ведомости — в этом порядке, как в образце
    static final String DIFF_ZACHET = "Дифференцированный зачет";
    static final String EXAM = "Экзамен";
    static final String CONTROL_WORK = "Контрольная работа";
    static final String PRACTICE = "Отчет по практике";
    static final String OTHER = "Форма не указана";
    private static final String[] FORM_ORDER = {DIFF_ZACHET, EXAM, CONTROL_WORK, PRACTICE, OTHER};

    private final SubjectRepository subjects;
    private final TeacherRepository teachers;
    private final SpecialtyRepository specialties;

    public StatementGenerator(SubjectRepository subjects, TeacherRepository teachers,
                              SpecialtyRepository specialties) {
        this.subjects = subjects;
        this.teachers = teachers;
        this.specialties = specialties;
    }

    // Одна ведомость = один предмет
    static class Statement {
        String subject;   // "ОГСЭ.03 Психология общения"
        String form;      // группа в сводной: "Экзамен", "Дифференцированный зачет", ...
        String teacher;   // "Курицына К.Е."
        LocalDate date;   // последняя пара предмета; null, если дат в расписании нет
    }

    // scheduleGroup — как группа подписана в недельной сетке расписания (может быть null), как в журнале
    public byte[] generate(InputStream contingent, InputStream schedule, InputStream academicPerformance,
                           String group, String scheduleGroup) throws IOException {
        return generate(contingent, schedule, academicPerformance, group, scheduleGroup, null);
    }

    // academicYear — учебный год, который ввели на сайте ("2025-2026").
    // Пусто или null — берём год из контингента ("2 семестр 25-26" -> "2025-2026").
    public byte[] generate(InputStream contingent, InputStream schedule, InputStream academicPerformance,
                           String group, String scheduleGroup, String academicYear) throws IOException {
        // 1. Читаем файлы. Контингент нужен дважды (студенты и шапка), поэтому держим его байты
        byte[] contingentBytes = contingent.readAllBytes();
        ContingentParser contingentParser = new ContingentParser();
        List<Student> students = contingentParser.parse(new ByteArrayInputStream(contingentBytes), group);
        if (students.isEmpty()) {
            throw new JournalException("В файле контингента нет студентов группы " + group);
        }
        GroupInfo info = contingentParser.readGroupInfo(new ByteArrayInputStream(contingentBytes), group);
        String year = info.getAcademicYear();
        if (academicYear != null && !academicYear.isBlank()) {
            year = academicYear.trim();
        }
        AcademicPerformance performance = new AcademicPerformanceParser(subjects).parse(academicPerformance, group);
        List<SubjectSchedule> schedules = new FgosScheduleParser(subjects)
                .parse(schedule, performance.getSubjects(), group, scheduleGroup);

        // 2. Список ведомостей: предметы из "Уч планы" и предметы из LXP, которых в плане нет (практика)
        List<Statement> statements = new ArrayList<>();
        for (SubjectSchedule s : schedules) {
            List<LocalDate> dates = s.getDates();
            LocalDate last = dates.isEmpty() ? null : dates.get(dates.size() - 1);
            statements.add(statement(s.getSubject(), s.getControlForm(), s.getTeacher(), last));
        }
        for (String subject : performance.getSubjects()) {
            if (FgosScheduleParser.find(schedules, subject) == null) {
                statements.add(statement(subject, "", null, null));
            }
        }
        statements = sortByForm(statements);

        // Дата документа — день последней аттестации
        LocalDate documentDate = null;
        for (Statement st : statements) {
            if (st.date != null && (documentDate == null || st.date.isAfter(documentDate))) {
                documentDate = st.date;
            }
        }

        Specialty specialty = specialties.findByGroup(group);

        // 3. Собираем книгу
        try (Workbook workbook = new XSSFWorkbook()) {
            Styles styles = new Styles(workbook);
            fillSummary(workbook.createSheet("Сводная ведомость"), styles, statements, students,
                    performance, info, year, specialty, group, documentDate);
            for (Statement st : statements) {
                // Имя листа — предмет без кода, как в образце ("Психология общения")
                Sheet sheet = workbook.createSheet(JournalGenerator.sheetName(workbook, withoutCode(st.subject)));
                fillSubject(sheet, styles, st, students, performance, info, year, specialty, group, documentDate);
            }

            // Excel пересчитает формулы сам, но программы-просмотрщики — нет.
            // Поэтому считаем все формулы сразу и сохраняем ответы в файле.
            workbook.getCreationHelper().createFormulaEvaluator().evaluateAll();

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            workbook.write(out);
            return out.toByteArray();
        }
    }

    private Statement statement(String subject, String controlForm, String scheduleTeacher, LocalDate date) {
        Statement st = new Statement();
        st.subject = subject;
        st.form = formGroup(subject, controlForm);
        st.date = date;
        // ФИО с инициалами из справочника; если там нет — фамилия из расписания
        st.teacher = teachers.findFioBySubject(subject);
        if (st.teacher == null || st.teacher.isEmpty()) {
            st.teacher = scheduleTeacher == null ? "" : scheduleTeacher;
        }
        return st;
    }

    // Форма аттестации из "Уч планы" -> группа в сводной ведомости.
    // "экз 6ч + 2ч конс" -> Экзамен, "дифзачет" -> Дифференцированный зачет, "контр" -> Контрольная работа.
    // Учебная и производственная практика (УП, ПП) -> Отчет по практике.
    static String formGroup(String subject, String controlForm) {
        String form = controlForm.toLowerCase();
        if (subject.startsWith("УП") || subject.startsWith("ПП")) {
            return PRACTICE;
        }
        if (form.startsWith("экз")) {
            return EXAM;
        }
        if (form.contains("зач")) {
            return DIFF_ZACHET;
        }
        if (form.contains("контр")) {
            return CONTROL_WORK;
        }
        return OTHER;
    }

    // Как форма пишется на листе предмета (в образце "зачет", а не "дифференцированный зачет")
    static String formOnSheet(String formGroup) {
        return switch (formGroup) {
            case DIFF_ZACHET, PRACTICE -> "зачет";
            case EXAM -> "экзамен";
            case CONTROL_WORK -> "контрольная работа";
            default -> "";
        };
    }

    // Порядок как в сводной: сначала все дифзачёты, потом экзамены и т.д.
    // Внутри группы — порядок учебного плана.
    private static List<Statement> sortByForm(List<Statement> statements) {
        List<Statement> sorted = new ArrayList<>();
        for (String form : FORM_ORDER) {
            for (Statement st : statements) {
                if (st.form.equals(form)) {
                    sorted.add(st);
                }
            }
        }
        return sorted;
    }

    // Лист "Сводная ведомость"
    private void fillSummary(Sheet sheet, Styles styles, List<Statement> statements, List<Student> allStudents,
                             AcademicPerformance performance, GroupInfo info, String year, Specialty specialty,
                             String group, LocalDate documentDate) {
        final int numberCol = 1;              // B
        final int fioCol = 2;                 // C
        final int firstSubjectCol = 3;        // D
        int lastCol = firstSubjectCol + statements.size() - 1;

        // Шапка
        setText(sheet, 1, numberCol, ORGANIZATION, styles.centerBold);
        merge(sheet, 1, 4, numberCol, Math.max(lastCol, fioCol));
        setText(sheet, 6, numberCol, "Сводная зачетно-экзаменационная ведомость", styles.centerBold);
        merge(sheet, 6, 6, numberCol, Math.max(lastCol, fioCol));
        setText(sheet, 8, numberCol, "Учебный год: " + year, styles.bold);
        setText(sheet, 8, firstSubjectCol + 3, "Семестр: " + number(info.getSemesterFromStart()), styles.bold);
        setText(sheet, 9, numberCol, "Специальность: " + (specialty == null ? "" : specialty.getName()), styles.bold);
        setText(sheet, 10, numberCol, "Квалификация: " + (specialty == null ? "" : capitalize(specialty.getQualification())),
                styles.bold);
        setText(sheet, 11, numberCol, "Курс: " + number(info.getCourse()), styles.bold);
        setText(sheet, 12, numberCol, "Группа: " + group, styles.bold);

        // Строка 14 — формы аттестации над своими предметами (объединённые клетки)
        int col = firstSubjectCol;
        int i = 0;
        while (i < statements.size()) {
            String form = statements.get(i).form;
            int start = col;
            while (i < statements.size() && statements.get(i).form.equals(form)) {
                setText(sheet, 13, col, "", styles.header);
                i++;
                col++;
            }
            setText(sheet, 13, start, form, styles.header);
            merge(sheet, 13, 13, start, col - 1);
        }

        // Строка 15 — заголовок таблицы
        setText(sheet, 14, numberCol, "№", styles.header);
        setText(sheet, 14, fioCol, "ФИО студента", styles.header);
        for (int s = 0; s < statements.size(); s++) {
            setText(sheet, 14, firstSubjectCol + s, displayName(statements.get(s).subject), styles.headerVertical);
        }
        sheet.getRow(14).setHeightInPoints(150);

        // Студенты: те, кто в группе на день последней аттестации
        List<Student> students = new ArrayList<>();
        for (Student student : allStudents) {
            if (inGroupOn(student, documentDate)) {
                students.add(student);
            }
        }
        int firstRow = 15;
        int row = firstRow;
        for (int n = 0; n < students.size(); n++) {
            Student student = students.get(n);
            setNumber(sheet, row, numberCol, n + 1, styles.cell);
            setText(sheet, row, fioCol, student.getFio(), styles.cellLeft);
            for (int s = 0; s < statements.size(); s++) {
                Statement st = statements.get(s);
                Cell cell = cell(sheet, row, firstSubjectCol + s);
                cell.setCellStyle(styles.cell);
                // Пришёл в группу после аттестации по предмету — клетка пустая
                if (inGroupOn(student, st.date)) {
                    putGrade(cell, performance.getExamGrade(student.getFio(), st.subject));
                }
            }
            row++;
        }
        int lastRow = row - 1;

        // Итоги по каждому предмету — формулами
        String[] titles = {
                "Рейтинг низкий (кол-во неуспевающих)",
                "Рейтинг средний (кол-во удов.)",
                "Рейтинг высокий (кол-во хор, отл.)",
                "Успеваемость",
                "Качество образования"
        };
        for (int t = 0; t < titles.length; t++) {
            setText(sheet, row + t, fioCol, titles[t], styles.cellLeftBold);
            for (int s = 0; s < statements.size(); s++) {
                int c = firstSubjectCol + s;
                String range = range(firstRow, lastRow, c);
                String formula = switch (t) {
                    case 0 -> lowFormula(range);
                    case 1 -> "COUNTIF(" + range + ",3)";
                    case 2 -> "COUNTIF(" + range + ",4)+COUNTIF(" + range + ",5)";
                    case 3 -> successFormula(range);
                    default -> qualityFormula(range);
                };
                Cell cell = cell(sheet, row + t, c);
                cell.setCellFormula(formula);
                cell.setCellStyle(t >= 3 ? styles.percent : styles.cell);
            }
        }
        row += titles.length;

        // Преподаватели
        setText(sheet, row, fioCol, "Преподаватели (подпись)", styles.cellLeftBold);
        setText(sheet, row + 1, fioCol, "Преподаватели Ф.И.О.", styles.cellLeftBold);
        for (int s = 0; s < statements.size(); s++) {
            // В строку подписи копируем ФИО с инициалами преподавателя (по центру)
            setText(sheet, row, firstSubjectCol + s, statements.get(s).teacher, styles.headerVertical);
            setText(sheet, row + 1, firstSubjectCol + s, statements.get(s).teacher, styles.headerVertical);
        }
        sheet.getRow(row).setHeightInPoints(100);
        sheet.getRow(row + 1).setHeightInPoints(100);
        row += 5;

        setText(sheet, row, numberCol, "Директор    _____________________", null);
        setText(sheet, row, firstSubjectCol, "/", null);
        setText(sheet, row, firstSubjectCol + 1, DIRECTOR, null);
        setText(sheet, row + 2, numberCol, "Дата: " + date(documentDate), null);

        sheet.setColumnWidth(0, 2 * 256);
        sheet.setColumnWidth(numberCol, 5 * 256);
        sheet.setColumnWidth(fioCol, 40 * 256);
        for (int s = 0; s < statements.size(); s++) {
            sheet.setColumnWidth(firstSubjectCol + s, 9 * 256);
        }
    }

    // Лист одного предмета
    private void fillSubject(Sheet sheet, Styles styles, Statement st, List<Student> allStudents,
                             AcademicPerformance performance, GroupInfo info, String year, Specialty specialty,
                             String group, LocalDate documentDate) {
        setText(sheet, 1, 0, ORGANIZATION, styles.centerBold);
        merge(sheet, 1, 3, 0, 7);
        sheet.getRow(1).setHeightInPoints(30);
        setText(sheet, 5, 0, "Зачетно-экзаменационная ведомость за " + number(info.getSemester())
                + " семестр " + year + " уч.г.", styles.centerBold);
        merge(sheet, 5, 5, 0, 7);
        setText(sheet, 7, 0, "Специальность: " + (specialty == null ? "" : specialty.getName()), styles.bold);
        setText(sheet, 9, 0, "Группа: " + group, styles.bold);
        setText(sheet, 9, 2, "Квалификация:", styles.bold);
        setText(sheet, 9, 3, specialty == null ? "" : specialty.getQualification(), null);
        setText(sheet, 11, 0, "Форма аттестации: " + formOnSheet(st.form), styles.bold);
        setText(sheet, 13, 0, "По: " + displayName(st.subject), styles.bold);
        setText(sheet, 13, 4, "Преподаватель:", styles.bold);
        setText(sheet, 13, 5, st.teacher, null);
        setText(sheet, 15, 0, "Дата проведения: " + date(st.date), styles.bold);

        // Таблица: № | ФИО (B:C) | Оценка | Подпись преподавателя (E:F)
        int row = 17;
        setText(sheet, row, 0, "№ п/п", styles.header);
        setText(sheet, row, 1, "ФИО студента", styles.header);
        setText(sheet, row, 2, "", styles.header);
        merge(sheet, row, row, 1, 2);
        setText(sheet, row, 3, "Оценка", styles.header);
        setText(sheet, row, 4, "Подпись преподавателя", styles.header);
        setText(sheet, row, 5, "", styles.header);
        merge(sheet, row, row, 4, 5);

        // В ведомость попадают те, кто в группе в день аттестации
        int firstRow = row + 1;
        int n = 0;
        for (Student student : allStudents) {
            if (!inGroupOn(student, st.date)) {
                continue;
            }
            row++;
            n++;
            setNumber(sheet, row, 0, n, styles.cell);
            setText(sheet, row, 1, student.getFio(), styles.cellLeft);
            setText(sheet, row, 2, "", styles.cellLeft);
            merge(sheet, row, row, 1, 2);
            Cell grade = cell(sheet, row, 3);
            grade.setCellStyle(styles.cell);
            putGrade(grade, performance.getExamGrade(student.getFio(), st.subject));
            // Подпись преподавателя: ФИО с инициалами по центру объединённой клетки E:F
            setText(sheet, row, 4, st.teacher, styles.cell);
            setText(sheet, row, 5, "", styles.cell);
            merge(sheet, row, row, 4, 5);
        }
        int lastRow = row;
        String range = range(firstRow, lastRow, 3);

        setText(sheet, row + 2, 0, "Успеваемость:", styles.bold);
        Cell success = cell(sheet, row + 2, 3);
        success.setCellFormula(successFormula(range));
        success.setCellStyle(styles.percentPlain);
        setText(sheet, row + 3, 0, "Качество образования:", styles.bold);
        Cell quality = cell(sheet, row + 3, 3);
        quality.setCellFormula(qualityFormula(range));
        quality.setCellStyle(styles.percentPlain);

        setText(sheet, row + 5, 0, "Директор", null);
        setText(sheet, row + 5, 2, "_________________", null);
        setText(sheet, row + 5, 3, "/", null);
        setText(sheet, row + 5, 4, DIRECTOR, null);
        setText(sheet, row + 7, 0, "Дата: " + date(documentDate), null);

        sheet.setColumnWidth(0, 7 * 256);
        sheet.setColumnWidth(1, 19 * 256);
        sheet.setColumnWidth(2, 22 * 256);
        sheet.setColumnWidth(3, 10 * 256);
        sheet.setColumnWidth(4, 17 * 256);
        sheet.setColumnWidth(5, 17 * 256);
    }

    // ---- Формулы (как в образце) ----

    // Неуспевающие: "н/а" и двойки
    static String lowFormula(String range) {
        return "COUNTIF(" + range + ",\"н/а\")+COUNTIF(" + range + ",2)";
    }

    // Успеваемость = аттестованные / все с оценкой. В образце: COUNTIF(D19:D28,"<>н/а")/COUNTA(D19:D28).
    // Пишем через COUNTA, чтобы пустые клетки (студент пришёл позже) не считались успевающими.
    // IFERROR — на случай, если оценок нет совсем (деления на 0 не будет).
    static String successFormula(String range) {
        return "IFERROR((COUNTA(" + range + ")-COUNTIF(" + range + ",\"н/а\"))/COUNTA(" + range + "),0)";
    }

    // Качество = (кол-во 4 + кол-во 5) / все с оценкой
    static String qualityFormula(String range) {
        return "IFERROR((COUNTIF(" + range + ",4)+COUNTIF(" + range + ",5))/COUNTA(" + range + "),0)";
    }

    // "D16:D25" по номерам строк и столбца (с нуля)
    private static String range(int firstRow, int lastRow, int column) {
        String letter = CellReference.convertNumToColString(column);
        return letter + (firstRow + 1) + ":" + letter + (lastRow + 1);
    }

    // ---- Помощники ----

    // Студент в группе в этот день?
    //   нет приказа — да;
    //   зачисление — да, если день не раньше даты приказа;
    //   перевод, отчисление, академ — да, если день раньше даты приказа.
    // day = null (дата неизвестна) — смотрим, в группе ли студент сейчас (после всех приказов).
    static boolean inGroupOn(Student student, LocalDate day) {
        if (!student.hasOrder() || student.getOrderDate() == null) {
            return true;
        }
        boolean enrolled = "зачисление".equals(student.getOrderType());
        if (day == null) {
            return enrolled;
        }
        if (enrolled) {
            return !day.isBefore(student.getOrderDate());
        }
        return day.isBefore(student.getOrderDate());
    }

    // Оценка 3, 4, 5 — числом; 2 или нет оценки — "н/а" (как в журнале)
    private static void putGrade(Cell cell, Integer grade) {
        if (grade == null || grade == 2) {
            cell.setCellValue("н/а");
        } else {
            cell.setCellValue(grade);
        }
    }

    // В источниках "ЕН003 Теория вероятностей...", в ведомости как в образце: "ЕН.03 ..."
    static String displayName(String subject) {
        return subject.replaceFirst("^ЕН0(\\d\\d) ", "ЕН.$1 ");
    }

    // "ОГСЭ.03 Психология общения" -> "Психология общения"
    static String withoutCode(String subject) {
        int space = subject.indexOf(' ');
        if (space > 0 && subject.substring(0, space).matches(".*\\d.*")) {
            return subject.substring(space + 1).trim();
        }
        return subject;
    }

    private static String date(LocalDate date) {
        return date == null ? "__.__.____" : date.format(DATE_FORMAT);
    }

    private static String number(int value) {
        return value == 0 ? "__" : String.valueOf(value);
    }

    private static String capitalize(String text) {
        return text.isEmpty() ? text : text.substring(0, 1).toUpperCase() + text.substring(1);
    }

    private static void merge(Sheet sheet, int firstRow, int lastRow, int firstCol, int lastCol) {
        if (firstRow != lastRow || firstCol != lastCol) {
            sheet.addMergedRegion(new CellRangeAddress(firstRow, lastRow, firstCol, lastCol));
        }
    }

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

    private static void setNumber(Sheet sheet, int rowNumber, int column, int value, CellStyle style) {
        Cell cell = cell(sheet, rowNumber, column);
        cell.setCellValue(value);
        cell.setCellStyle(style);
    }

    // Оформление клеток: Times New Roman 12, как в образце
    private static class Styles {
        CellStyle bold;           // жирный текст
        CellStyle centerBold;     // жирный по центру с переносом строк (шапка)
        CellStyle header;         // заголовок таблицы: жирный, рамка, по центру
        CellStyle headerVertical; // заголовок, повёрнутый вертикально (названия предметов)
        CellStyle cell;           // клетка таблицы с рамкой, по центру
        CellStyle cellLeft;       // клетка с рамкой, текст слева (ФИО)
        CellStyle cellLeftBold;   // то же, жирным (подписи итогов)
        CellStyle percent;        // проценты в таблице: 0.00%
        CellStyle percentPlain;   // проценты без рамки

        Styles(Workbook workbook) {
            Font font = workbook.createFont();
            font.setFontName("Times New Roman");
            font.setFontHeightInPoints((short) 12);
            Font boldFont = workbook.createFont();
            boldFont.setFontName("Times New Roman");
            boldFont.setFontHeightInPoints((short) 12);
            boldFont.setBold(true);
            short percentFormat = workbook.createDataFormat().getFormat("0.00%");

            bold = workbook.createCellStyle();
            bold.setFont(boldFont);

            centerBold = workbook.createCellStyle();
            centerBold.setFont(boldFont);
            centerBold.setAlignment(HorizontalAlignment.CENTER);
            centerBold.setVerticalAlignment(VerticalAlignment.CENTER);
            centerBold.setWrapText(true);

            header = bordered(workbook, boldFont, HorizontalAlignment.CENTER);
            header.setWrapText(true);

            headerVertical = bordered(workbook, boldFont, HorizontalAlignment.CENTER);
            headerVertical.setWrapText(true);
            headerVertical.setRotation((short) 90);

            cell = bordered(workbook, font, HorizontalAlignment.CENTER);
            cellLeft = bordered(workbook, font, HorizontalAlignment.LEFT);
            cellLeftBold = bordered(workbook, boldFont, HorizontalAlignment.LEFT);

            percent = bordered(workbook, font, HorizontalAlignment.CENTER);
            percent.setDataFormat(percentFormat);

            percentPlain = workbook.createCellStyle();
            percentPlain.setFont(boldFont);
            percentPlain.setDataFormat(percentFormat);
        }

        private static CellStyle bordered(Workbook workbook, Font font, HorizontalAlignment align) {
            CellStyle style = workbook.createCellStyle();
            style.setFont(font);
            style.setAlignment(align);
            style.setVerticalAlignment(VerticalAlignment.CENTER);
            style.setBorderTop(BorderStyle.THIN);
            style.setBorderBottom(BorderStyle.THIN);
            style.setBorderLeft(BorderStyle.THIN);
            style.setBorderRight(BorderStyle.THIN);
            return style;
        }
    }
}
