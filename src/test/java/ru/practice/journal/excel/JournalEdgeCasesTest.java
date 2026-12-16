package ru.practice.journal.excel;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import ru.practice.journal.repository.SubjectRepository;
import ru.practice.journal.repository.TeacherRepository;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

// Граничные случаи сборки журнала.
//
// Контингент, тематические планы и успеваемость берём настоящие (из src/test/resources),
// а маленькое расписание ФГОС с одним предметом собираем в коде через POI —
// так можно поставить любые часы и даты.
//
// Нужные студенты из контингента:
//   Верещагин   — перевод с 01.04.2026
//   Прянишников — отчисление с 21.04.2026
//   Ветошкин    — без приказа
// У всех троих в успеваемости по "ОП.10 Численные методы" стоит 3.
class JournalEdgeCasesTest {

    private static final String GROUP = "2Р1-НН-9.24";
    private static final String SUBJECT = "ОП.10 Численные методы";

    // Три занятия: первое — в день приказа Верещагина, последнее — в день приказа Прянишникова
    private static final LocalDate[] DATES = {
            LocalDate.of(2026, 4, 1),
            LocalDate.of(2026, 4, 10),
            LocalDate.of(2026, 4, 21),
    };

    // ---------- Приказ в день занятия ----------

    @Test
    void orderOnFirstLessonDay() throws Exception {
        // Приказ 01.04 = день первого занятия: серые ВСЕ клетки, начиная с первой,
        // итоговая пустая (ушёл до экзамена)
        Sheet sheet = journal(6).getSheet("Ж " + SUBJECT);
        Row row = studentRow(sheet, "Верещагин");

        assertEquals(true, isGray(row.getCell(3)));
        assertEquals(true, isGray(row.getCell(4)));
        assertEquals(true, isGray(row.getCell(5)));
        assertNull(grade(row.getCell(7)), "итоговая должна быть пустой");
    }

    @Test
    void orderOnLastLessonDay() throws Exception {
        // Приказ 21.04 = день последнего занятия: серая только последняя клетка,
        // итоговая пустая (по правилу Вовы: приказ не позже последней даты = ушёл до экзамена)
        Sheet sheet = journal(6).getSheet("Ж " + SUBJECT);
        Row row = studentRow(sheet, "Прянишников");

        assertEquals(false, isGray(row.getCell(3)));
        assertEquals(false, isGray(row.getCell(4)));
        assertEquals(true, isGray(row.getCell(5)));
        assertNull(grade(row.getCell(7)), "итоговая должна быть пустой");
    }

    @Test
    void studentWithoutOrderHasGrade() throws Exception {
        // Для сравнения: без приказа клетки белые, итоговая = оценка за экзамен
        Sheet sheet = journal(6).getSheet("Ж " + SUBJECT);
        Row row = studentRow(sheet, "Ветошкин");

        assertEquals(false, isGray(row.getCell(5)));
        assertEquals(3, grade(row.getCell(6)));  // экзамен
        assertEquals(3, grade(row.getCell(7)));  // итоговая
    }

    // ---------- Часы ----------

    @Test
    void zeroHoursTakesAllDates() throws Exception {
        // 0 часов в плане: по часам не посчитать, поэтому занятий = сколько дат в расписании (3)
        Workbook journal = journal(0);
        assertEquals(3, lessonRows(journal.getSheet(SUBJECT)));
    }

    @Test
    void oddHoursRoundDown() throws Exception {
        // 5 часов: одно занятие = 2 часа, 5 / 2 = 2 занятия (остаток 1 час отбрасываем)
        Workbook journal = journal(5);
        assertEquals(2, lessonRows(journal.getSheet(SUBJECT)));
        // в журнале посещаемости остаются все 3 даты
        assertNotNull(journal.getSheet("Ж " + SUBJECT).getRow(9).getCell(5));
    }

    @Test
    void moreHoursThanDates() throws Exception {
        // 20 часов = 10 занятий, но в расписании только 3 даты: строк столько, сколько дат
        assertEquals(3, lessonRows(journal(20).getSheet(SUBJECT)));
    }

    // ---------- Помощники ----------

    // Собирает журнал, где в расписании ФГОС один предмет с заданными часами и датами DATES
    private static Workbook journal(int hours) throws Exception {
        JournalGenerator generator = new JournalGenerator(new SubjectRepository(), new TeacherRepository());
        byte[] xlsx;
        try (InputStream contingent = resource("/contingent.docx");
             InputStream plan = resource("/thematic_plan.docx");
             InputStream ap = resource("/academic_performance.xlsx")) {
            xlsx = generator.generate(contingent, plan, fgos(hours), ap, GROUP);
        }
        return new XSSFWorkbook(new ByteArrayInputStream(xlsx));
    }

    // Маленький файл расписания ФГОС: лист "Уч планы" (1 предмет) и лист "Расписание общее"
    private static InputStream fgos(int hours) throws Exception {
        Workbook wb = new XSSFWorkbook();

        Row planRow = wb.createSheet("Уч планы").createRow(0);
        planRow.createCell(0).setCellValue(SUBJECT);
        planRow.createCell(1).setCellValue(hours);

        Sheet schedule = wb.createSheet("Расписание общее");
        CellStyle dateStyle = wb.createCellStyle();
        dateStyle.setDataFormat(wb.createDataFormat().getFormat("dd.mm.yyyy")); // иначе дата = просто число
        for (int i = 0; i < DATES.length; i++) {
            Row row = schedule.createRow(i);
            Cell date = row.createCell(2);
            date.setCellValue(DATES[i]);
            date.setCellStyle(dateStyle);
            row.createCell(4).setCellValue("Численные методы"); // в расписании без кода
            row.createCell(6).setCellValue("Калинина");
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        wb.write(out);
        wb.close();
        return new ByteArrayInputStream(out.toByteArray());
    }

    private static InputStream resource(String name) {
        InputStream in = JournalEdgeCasesTest.class.getResourceAsStream(name);
        assertNotNull(in, "Нет файла " + name);
        return in;
    }

    // Строка студента на листе посещаемости (ФИО в столбце C, строки студентов с 11-й)
    private static Row studentRow(Sheet sheet, String lastName) {
        for (int i = 10; i <= sheet.getLastRowNum(); i++) {
            Row row = sheet.getRow(i);
            if (row != null && row.getCell(2) != null
                    && row.getCell(2).getStringCellValue().startsWith(lastName + " ")) {
                return row;
            }
        }
        throw new AssertionError("Нет студента " + lastName);
    }

    private static boolean isGray(Cell cell) {
        return cell.getCellStyle().getFillPattern() == FillPatternType.SOLID_FOREGROUND;
    }

    // Оценка в клетке или null, если клетка пустая
    private static Integer grade(Cell cell) {
        if (cell == null || cell.getCellType() != CellType.NUMERIC) {
            return null;
        }
        return (int) cell.getNumericCellValue();
    }

    // Сколько строк занятий на листе учёта: с 9-й строки до "Всего кол-во часов:"
    private static int lessonRows(Sheet sheet) {
        int count = 0;
        for (int i = 8; ; i++) {
            Cell title = sheet.getRow(i).getCell(2);
            if (title.getStringCellValue().equals("Всего кол-во часов:")) {
                return count;
            }
            count++;
        }
    }
}
