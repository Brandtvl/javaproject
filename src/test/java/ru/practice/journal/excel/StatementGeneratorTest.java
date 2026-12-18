package ru.practice.journal.excel;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import ru.practice.journal.model.Student;
import ru.practice.journal.repository.SpecialtyRepository;
import ru.practice.journal.repository.SubjectRepository;
import ru.practice.journal.repository.TeacherRepository;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Зачётные ведомости по образцу 2R1-NN-9_24_Zachetnye_vedomosti_gotov.xlsx
// на файлах двух групп (src/test/resources/two_groups).
class StatementGeneratorTest {

    private Workbook generate(String group) throws Exception {
        byte[] xlsx = new StatementGenerator(new SubjectRepository(), new TeacherRepository(),
                new SpecialtyRepository()).generate(
                file("contingent.docx"), file("fgos_schedule.xlsx"), file("academic_performance.xlsx"),
                group, null);
        return new XSSFWorkbook(new ByteArrayInputStream(xlsx));
    }

    private InputStream file(String name) {
        return getClass().getResourceAsStream("/two_groups/" + name);
    }

    private String text(Sheet sheet, int row, int col) {
        return sheet.getRow(row).getCell(col).getStringCellValue();
    }

    // Длинные имена листов Excel обрезает до 31 символа, поэтому ищем по началу
    private Sheet sheetStartingWith(Workbook book, String start) {
        for (Sheet sheet : book) {
            if (sheet.getSheetName().startsWith(start)) {
                return sheet;
            }
        }
        return null;
    }

    // Номер строки, где в столбце A написан этот текст
    private int findRow(Sheet sheet, String text) {
        for (int r = 0; r <= sheet.getLastRowNum(); r++) {
            Cell cell = sheet.getRow(r) == null ? null : sheet.getRow(r).getCell(0);
            if (cell != null && cell.toString().equals(text)) {
                return r;
            }
        }
        return -1;
    }

    @Test
    void summarySheetHasHeaderFromContingent() throws Exception {
        Sheet summary = generate("2Р1-НН-9.24").getSheetAt(0);
        assertEquals("Сводная ведомость", summary.getSheetName());
        assertEquals("Учебный год: 2025-2026", text(summary, 8, 1));
        assertEquals("Семестр: 4", text(summary, 8, 6));
        assertEquals("Специальность: 09.02.07 Информационные системы и программирование", text(summary, 9, 1));
        assertEquals("Курс: 2", text(summary, 11, 1));
        assertEquals("Группа: 2Р1-НН-9.24", text(summary, 12, 1));
        // Первая группа предметов — дифзачёты, первый предмет — Психология общения
        assertEquals("Дифференцированный зачет", text(summary, 13, 3));
        assertEquals("ОГСЭ.03 Психология общения", text(summary, 14, 3));
    }

    @Test
    void subjectSheetDateIsLastLesson() throws Exception {
        Workbook book = generate("2Р1-НН-9.24");
        Sheet sheet = book.getSheet("Психология общения");
        assertEquals("Форма аттестации: зачет", text(sheet, 11, 0));
        assertEquals("По: ОГСЭ.03 Психология общения", text(sheet, 13, 0));
        assertEquals("Курицына К.Е.", text(sheet, 13, 5));
        // Последняя пара психологии в расписании — 19.06.2026 (как в образце ведомости)
        assertEquals("Дата проведения: 19.06.2026", text(sheet, 15, 0));

        // Экзамены и контрольные тоже на своих листах
        assertEquals("Форма аттестации: экзамен", text(sheetStartingWith(book, "Основы алгоритмизации"), 11, 0));
        assertEquals("По: ЕН.03 Теория вероятностей и математическая статистика",
                text(sheetStartingWith(book, "Теория вероятностей"), 13, 0));
    }

    @Test
    void formulasAreWrittenAndCalculated() throws Exception {
        Sheet sheet = generate("2Р1-НН-9.24").getSheet("Психология общения");
        int row = findRow(sheet, "Успеваемость:");
        Cell success = sheet.getRow(row).getCell(3);
        assertTrue(success.getCellFormula().startsWith("IFERROR((COUNTA(D19:"));
        double value = success.getNumericCellValue(); // посчитано при создании файла
        assertTrue(value >= 0 && value <= 1);
        assertTrue(sheet.getRow(row + 1).getCell(3).getCellFormula().contains("COUNTIF(D19:"));
    }

    @Test
    void leftStudentsAreNotInStatementAfterOrder() throws Exception {
        // Верещагин переведён 01.04.2026 — в июньской ведомости его нет
        Sheet sheet = generate("2Р1-НН-9.24").getSheet("Психология общения");
        for (int r = 18; r < 40; r++) {
            if (sheet.getRow(r) != null && sheet.getRow(r).getCell(1) != null) {
                assertFalse(sheet.getRow(r).getCell(1).getStringCellValue().startsWith("Верещагин"));
            }
        }
        // А Бессонов (без приказа) есть
        assertEquals("Бессонов Лаврентий Дорофеевич", text(sheet, 18, 1));
    }

    // Год с сайта важнее года из контингента; подпись = ФИО преподавателя; новый директор
    @Test
    void yearFromSiteTeacherSignatureAndDirector() throws Exception {
        byte[] xlsx = new StatementGenerator(new SubjectRepository(), new TeacherRepository(),
                new SpecialtyRepository()).generate(
                file("contingent.docx"), file("fgos_schedule.xlsx"), file("academic_performance.xlsx"),
                "2Р1-НН-9.24", null, "2026-2027");
        Workbook book = new XSSFWorkbook(new ByteArrayInputStream(xlsx));
        assertEquals("Учебный год: 2026-2027", text(book.getSheetAt(0), 8, 1));

        Sheet sheet = book.getSheet("Психология общения");
        assertEquals("Зачетно-экзаменационная ведомость за 2 семестр 2026-2027 уч.г.", text(sheet, 5, 0));
        assertEquals("Курицына К.Е.", text(sheet, 18, 4)); // подпись у первого студента
        int director = findRow(sheet, "Директор");
        assertEquals("Умилина Г.В.", text(sheet, director, 4));
    }

    @Test
    void designGroupGetsDesignSpecialty() throws Exception {
        Sheet summary = generate("2Д1-НН-9.24").getSheetAt(0);
        assertEquals("Специальность: 54.02.01 Дизайн (по отраслям)", text(summary, 9, 1));
    }

    @Test
    void unknownGroupIsError() {
        assertThrows(JournalException.class, () -> generate("9Х9-НН-9.24"));
    }

    @Test
    void helpers() {
        assertEquals(StatementGenerator.EXAM, StatementGenerator.formGroup("ОП.04 Основы", "экз 6ч + 2ч конс"));
        assertEquals(StatementGenerator.DIFF_ZACHET, StatementGenerator.formGroup("ОП.10 Численные", "дифзачет"));
        assertEquals(StatementGenerator.CONTROL_WORK, StatementGenerator.formGroup("ОП.10 Численные", "контр"));
        assertEquals(StatementGenerator.PRACTICE, StatementGenerator.formGroup("УП.08 Учебная практика", ""));
        assertEquals(StatementGenerator.OTHER, StatementGenerator.formGroup("ОП.01 Что-то", ""));
        assertEquals("ЕН.03 Теория", StatementGenerator.displayName("ЕН003 Теория"));
        assertEquals("Психология общения", StatementGenerator.withoutCode("ОГСЭ.03 Психология общения"));

        Student left = new Student("А", "перевод", "1", LocalDate.of(2026, 4, 1));
        assertTrue(StatementGenerator.inGroupOn(left, LocalDate.of(2026, 3, 31)));
        assertFalse(StatementGenerator.inGroupOn(left, LocalDate.of(2026, 4, 1)));
        Student came = new Student("Б", "зачисление", "2", LocalDate.of(2026, 4, 16));
        assertFalse(StatementGenerator.inGroupOn(came, LocalDate.of(2026, 4, 15)));
        assertTrue(StatementGenerator.inGroupOn(came, LocalDate.of(2026, 6, 19)));
    }
}
