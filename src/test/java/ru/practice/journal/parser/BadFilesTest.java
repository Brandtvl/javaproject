package ru.practice.journal.parser;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;
import ru.practice.journal.repository.SubjectRepository;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

// Плохие файлы: пустые, не того формата, без нужного листа или столбца.
// Каждый парсер должен бросить BadFileException с понятным русским текстом
// (а не NullPointerException или исключение POI).
//
// Тестовые файлы маленькие и создаются прямо в коде через POI,
// настоящие файлы из src/test/resources не трогаем.
class BadFilesTest {

    private static final String GROUP = "2Р1-НН-9.24";

    // ---------- Пустой файл (0 байт) ----------

    @Test
    void emptyAcademicPerformance() {
        BadFileException e = assertThrows(BadFileException.class,
                () -> new AcademicPerformanceParser().parse(empty(), GROUP));
        assertEquals("Файл успеваемости пустой", e.getMessage());
    }

    @Test
    void emptyFgos() {
        BadFileException e = assertThrows(BadFileException.class,
                () -> new FgosScheduleParser(new SubjectRepository()).parse(empty()));
        assertEquals("Файл расписания ФГОС пустой", e.getMessage());
    }

    @Test
    void emptyContingent() {
        BadFileException e = assertThrows(BadFileException.class,
                () -> new ContingentParser().parse(empty(), GROUP));
        assertEquals("Файл контингента пустой", e.getMessage());
    }

    @Test
    void emptyThematicPlan() {
        BadFileException e = assertThrows(BadFileException.class,
                () -> new ThematicPlanParser(new SubjectRepository()).parse(empty()));
        assertEquals("Файл тематических планов пустой", e.getMessage());
    }

    // ---------- Не тот формат ----------

    @Test
    void textInsteadOfXlsx() {
        InputStream in = new ByteArrayInputStream("это не excel".getBytes());
        BadFileException e = assertThrows(BadFileException.class,
                () -> new AcademicPerformanceParser().parse(in, GROUP));
        assertEquals("Файл успеваемости не открывается. Нужен файл Excel (.xlsx)", e.getMessage());
    }

    @Test
    void xlsxInsteadOfDocx() throws Exception {
        // Перепутали поля формы: в контингент загрузили Excel
        InputStream in = xlsx(new XSSFWorkbook());
        BadFileException e = assertThrows(BadFileException.class,
                () -> new ContingentParser().parse(in, GROUP));
        assertEquals("Файл контингента не открывается. Нужен файл Word (.docx)", e.getMessage());
    }

    // ---------- Нет нужного листа ----------

    @Test
    void academicPerformanceWithoutReportSheet() throws Exception {
        Workbook wb = new XSSFWorkbook();
        wb.createSheet("Лист1");

        BadFileException e = assertThrows(BadFileException.class,
                () -> new AcademicPerformanceParser().parse(xlsx(wb), GROUP));
        assertEquals("В файле успеваемости нет листа «Отчет»", e.getMessage());
    }

    @Test
    void groupsWithoutReportSheet() throws Exception {
        // Список групп для сайта читается тем же листом — та же ошибка
        Workbook wb = new XSSFWorkbook();
        wb.createSheet("Лист1");

        BadFileException e = assertThrows(BadFileException.class,
                () -> new AcademicPerformanceParser().readGroups(xlsx(wb)));
        assertEquals("В файле успеваемости нет листа «Отчет»", e.getMessage());
    }

    @Test
    void fgosWithoutPlanSheet() throws Exception {
        Workbook wb = new XSSFWorkbook();
        wb.createSheet("Расписание общее");

        BadFileException e = assertThrows(BadFileException.class,
                () -> new FgosScheduleParser(new SubjectRepository()).parse(xlsx(wb)));
        assertEquals("В файле расписания ФГОС нет листа «Уч планы»", e.getMessage());
    }

    @Test
    void fgosWithoutScheduleSheet() throws Exception {
        // Раньше здесь был NullPointerException (Issue про понятные ошибки)
        Workbook wb = new XSSFWorkbook();
        wb.createSheet("Уч планы");

        BadFileException e = assertThrows(BadFileException.class,
                () -> new FgosScheduleParser(new SubjectRepository()).parse(xlsx(wb)));
        assertEquals("В файле расписания ФГОС нет листа «Расписание общее»", e.getMessage());
    }

    // ---------- Нет нужного столбца ----------

    @Test
    void academicPerformanceWithoutSubjectColumn() throws Exception {
        // Нет ни "Дисциплина ФГОС", ни "Название дисциплины" (в G что-то другое)
        Workbook wb = new XSSFWorkbook();
        addRow(wb.createSheet("Отчет"), 0, "Фамилия студента", "Имя студента", "Отчество студента",
                "Группа", "Группа ФГОС", "Название дисциплины LXP", "Комментарий", "Конечные баллы");

        BadFileException e = assertThrows(BadFileException.class,
                () -> new AcademicPerformanceParser().parse(xlsx(wb), GROUP));
        assertEquals("В файле успеваемости на листе «Отчет» нет столбца «Дисциплина ФГОС» или «Название дисциплины»",
                e.getMessage());
    }

    @Test
    void academicPerformanceEmptySheet() throws Exception {
        // Лист есть, но совсем пустой (нет даже заголовков)
        Workbook wb = new XSSFWorkbook();
        wb.createSheet("Отчет");

        BadFileException e = assertThrows(BadFileException.class,
                () -> new AcademicPerformanceParser().parse(xlsx(wb), GROUP));
        assertEquals("В файле успеваемости на листе «Отчет» нет столбца «Фамилия студента» или «Фамилия»",
                e.getMessage());
    }

    @Test
    void gradeIsNotNumber() throws Exception {
        Sheet sheet = reportWithHeader();
        addRow(sheet, 1, "Иванов", "Иван", "Иванович", "2ВР/24", GROUP, "XML", "ОП.10 Численные методы", "пять");

        BadFileException e = assertThrows(BadFileException.class,
                () -> new AcademicPerformanceParser().parse(xlsx(sheet.getWorkbook()), GROUP));
        assertEquals("В файле успеваемости в строке 2 оценка «пять» — не число", e.getMessage());
    }

    @Test
    void correctSmallAcademicPerformanceIsRead() throws Exception {
        // Проверка, что сами тестовые файлы собраны правильно: хороший файл читается
        Sheet sheet = reportWithHeader();
        addRow(sheet, 1, "Иванов", "Иван", "Иванович", "2ВР/24", GROUP, "XML", "ОП.10 Численные методы", "5");

        var ap = new AcademicPerformanceParser().parse(xlsx(sheet.getWorkbook()), GROUP);
        assertEquals(5, ap.getExamGrade("Иванов Иван Иванович", "ОП.10 Численные методы"));
    }

    // ---------- Тематические планы: docx без планов ----------

    @Test
    void thematicPlanWithoutPlans() throws Exception {
        // Обычный docx, но в нём нет ни одного "Тематический план ..."
        // (например, по ошибке загрузили контингент)
        XWPFDocument doc = new XWPFDocument();
        doc.createParagraph().createRun().setText("Просто текст");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        doc.write(out);
        doc.close();

        BadFileException e = assertThrows(BadFileException.class,
                () -> new ThematicPlanParser(new SubjectRepository())
                        .parse(new ByteArrayInputStream(out.toByteArray())));
        assertEquals("В файле тематических планов не найдено ни одного «Тематический план ...»", e.getMessage());
    }

    // ---------- Помощники ----------

    private static InputStream empty() {
        return new ByteArrayInputStream(new byte[0]);
    }

    // Книга Excel -> поток байтов, как будто это загруженный файл
    private static InputStream xlsx(Workbook wb) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        wb.write(out);
        wb.close();
        return new ByteArrayInputStream(out.toByteArray());
    }

    // Лист "Отчет" с правильными заголовками, как в настоящей выгрузке LXP
    private static Sheet reportWithHeader() {
        Sheet sheet = new XSSFWorkbook().createSheet("Отчет");
        addRow(sheet, 0, "Фамилия студента", "Имя студента", "Отчество студента", "Группа",
                "Группа ФГОС", "Название дисциплины LXP", "Дисциплина ФГОС", "Конечные баллы (5-зн система)");
        return sheet;
    }

    private static void addRow(Sheet sheet, int number, String... values) {
        Row row = sheet.createRow(number);
        for (int i = 0; i < values.length; i++) {
            row.createCell(i).setCellValue(values[i]);
        }
    }
}
