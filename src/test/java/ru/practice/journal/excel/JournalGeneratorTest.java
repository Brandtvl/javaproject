package ru.practice.journal.excel;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import ru.practice.journal.repository.SubjectRepository;
import ru.practice.journal.repository.TeacherRepository;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Собираем журнал из настоящих файлов (src/test/resources) и проверяем результат.
class JournalGeneratorTest {

    private static final String GROUP = "2Р1-НН-9.24";

    private static Workbook journal;

    @BeforeAll
    static void generate() throws Exception {
        JournalGenerator generator = new JournalGenerator(new SubjectRepository(), new TeacherRepository());
        byte[] xlsx = generator.generate(
                open("/contingent.docx"),
                open("/thematic_plan.docx"),
                open("/fgos_schedule.xlsx"),
                open("/academic_performance.xlsx"),
                GROUP);

        // Сохраняем пример, чтобы открыть его в Excel руками: target/journal-example.xlsx
        Files.write(Path.of("target", "journal-example.xlsx"), xlsx);

        journal = new XSSFWorkbook(new ByteArrayInputStream(xlsx));
    }

    private static InputStream open(String name) {
        InputStream in = JournalGeneratorTest.class.getResourceAsStream(name);
        assertNotNull(in, "нет файла " + name + " в src/test/resources");
        return in;
    }

    // Клетка листа по номеру строки и столбца, как в Excel: row 11, column 4 = D11
    private static Cell cell(Sheet sheet, int excelRow, int excelColumn) {
        Row row = sheet.getRow(excelRow - 1);
        return row.getCell(excelColumn - 1);
    }

    @Test
    void twoSheetsForEverySubject() {
        // 13 предметов в расписании -> 26 листов
        assertEquals(26, journal.getNumberOfSheets());
        assertNotNull(journal.getSheet("Ж ОГСЭ.03 Психология общения"));
        assertNotNull(journal.getSheet("ОГСЭ.03 Психология общения"));
    }

    @Test
    void sheetNamesAreShortened() {
        for (int i = 0; i < journal.getNumberOfSheets(); i++) {
            assertTrue(journal.getSheetName(i).length() <= 31);
        }
        // "Ж МДК.05.01 Проектирование и дизайн информационных систем" -> первые 31 символ
        assertNotNull(journal.getSheet("Ж МДК.05.01 Проектирование и ди"));
    }

    @Test
    void headerOfAttendanceSheet() {
        Sheet sheet = journal.getSheet("Ж ОГСЭ.03 Психология общения");

        assertEquals(GROUP, cell(sheet, 4, 4).getStringCellValue());
        assertEquals("ОГСЭ.03 Психология общения", cell(sheet, 5, 4).getStringCellValue());
        assertEquals("Курицына К.Е.", cell(sheet, 7, 4).getStringCellValue());
    }

    @Test
    void datesLikeInSample() {
        Sheet sheet = journal.getSheet("Ж ОГСЭ.03 Психология общения");

        // В образце: первая дата 16.01.2026 (D10), последняя 19.06.2026 (Y10)
        assertEquals(LocalDate.of(2026, 1, 16), cell(sheet, 10, 4).getLocalDateTimeCellValue().toLocalDate());
        assertEquals(LocalDate.of(2026, 6, 19), cell(sheet, 10, 25).getLocalDateTimeCellValue().toLocalDate());
        assertEquals("Итоговая оценка", cell(sheet, 10, 27).getStringCellValue());
    }

    @Test
    void studentWithOrderIsGrayFromOrderDate() {
        Sheet sheet = journal.getSheet("Ж ОГСЭ.03 Психология общения");

        // Верещагин — 2-й в списке (строка 12), приказ о переводе от 01.04.2026.
        // Рядом с ФИО только номер приказа, сам приказ — внизу листа
        assertEquals("Верещагин Пантелеймон Прокофьевич 1", cell(sheet, 12, 3).getStringCellValue());

        // 27.03.2026 (столбец N = 14) — ещё белая, 03.04.2026 (столбец O = 15) — уже серая
        assertEquals(FillPatternType.NO_FILL, cell(sheet, 12, 14).getCellStyle().getFillPattern());
        assertEquals(FillPatternType.SOLID_FOREGROUND, cell(sheet, 12, 15).getCellStyle().getFillPattern());

        // У Бессонова приказа нет: все клетки белые
        assertEquals(FillPatternType.NO_FILL, cell(sheet, 11, 15).getCellStyle().getFillPattern());
    }

    @Test
    void finalGradeIsExamGrade() {
        Sheet sheet = journal.getSheet("Ж ОГСЭ.05 Физическая культура");

        // Мамонтов — 8-й в списке (строка 18), экзамен по физкультуре = 5
        assertEquals("Мамонтов Елеазар Артемьевич", cell(sheet, 18, 3).getStringCellValue());
        int lastColumn = sheet.getRow(9).getLastCellNum(); // столбец "Итоговая оценка"
        assertEquals(5, (int) cell(sheet, 18, lastColumn).getNumericCellValue());

        // Текущие оценки: несколько штук, среднее = итоговой
        double sum = 0;
        int count = 0;
        for (int column = 4; column < lastColumn - 1; column++) {
            Cell c = cell(sheet, 18, column);
            if (c != null && c.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC) {
                sum += c.getNumericCellValue();
                count++;
            }
        }
        assertTrue(count > 0);
        assertEquals(5.0, sum / count);
    }

    @Test
    void noFinalGradeForStudentWhoLeftBeforeExam() {
        Sheet sheet = journal.getSheet("Ж ОГСЭ.03 Психология общения");
        int lastColumn = sheet.getRow(9).getLastCellNum(); // столбец "Итоговая оценка"

        // Прянишников — 11-й (строка 21), отчислен 21.04.2026: экзамен и итоговая пустые
        assertTrue(cell(sheet, 21, 3).getStringCellValue().startsWith("Прянишников"));
        assertEquals("", cell(sheet, 21, lastColumn - 1).toString());
        assertEquals("", cell(sheet, 21, lastColumn).toString());
    }

    @Test
    void lessonsSheet() {
        Sheet sheet = journal.getSheet("ОГСЭ.03 Психология общения");

        assertEquals("Курицына К.Е.", cell(sheet, 6, 3).getStringCellValue());
        assertEquals(LocalDate.of(2026, 1, 16), cell(sheet, 9, 2).getLocalDateTimeCellValue().toLocalDate());
        assertEquals("Тема 1. Введение в учебную дисциплину", cell(sheet, 9, 3).getStringCellValue());
        assertEquals(2, (int) cell(sheet, 9, 4).getNumericCellValue());
    }

    @Test
    void extraLessonsAreExamPreparation() {
        // У численных методов дат больше, чем часов в плане -> в конце "Подготовка к экзамену"
        Sheet sheet = journal.getSheet("ОП.10 Численные методы");

        int lastLesson = sheet.getLastRowNum() - 4; // ниже: "Всего", 2 пустые строки, "Подпись педагога"
        assertEquals("Подготовка к экзамену", sheet.getRow(lastLesson).getCell(2).getStringCellValue());
    }

    @Test
    void shortSheetName() {
        Workbook workbook = new XSSFWorkbook();
        String name = "Ж МДК.05.01 Проектирование и дизайн информационных систем";

        String first = JournalGenerator.sheetName(workbook, name);
        workbook.createSheet(first);
        String second = JournalGenerator.sheetName(workbook, name);

        assertEquals("Ж МДК.05.01 Проектирование и ди", first);
        assertEquals("Ж МДК.05.01 Проектирование и 2", second);
        assertEquals("Лист 1", JournalGenerator.sheetName(new XSSFWorkbook(), "Лист:1"));
    }
}
