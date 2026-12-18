package ru.practice.journal.excel;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import ru.practice.journal.parser.FgosScheduleParser;
import ru.practice.journal.repository.SubjectRepository;
import ru.practice.journal.repository.TeacherRepository;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Файлы, в которых сразу две группы: 2Р1-НН-9.24 и 2Д1-НН-9.24 (src/test/resources/two_groups).
// В "Уч планах" два блока (по одному на группу), "Расписание общее" только у 2Р1,
// даты 2Д1 берутся из недельной сетки, где группа подписана "2Д/24-1".
class TwoGroupsTest {

    private Workbook generate(String group) throws Exception {
        byte[] xlsx = new JournalGenerator(new SubjectRepository(), new TeacherRepository()).generate(
                file("contingent.docx"), file("thematic_plan.docx"),
                file("fgos_schedule.xlsx"), file("academic_performance.xlsx"), group);
        return new XSSFWorkbook(new ByteArrayInputStream(xlsx));
    }

    private java.io.InputStream file(String name) {
        return getClass().getResourceAsStream("/two_groups/" + name);
    }

    // Строка 5 (номер 4 с нуля), столбец D: название предмета; строка 7: преподаватель
    private String cell(Sheet sheet, int row) {
        return sheet.getRow(row).getCell(3).getStringCellValue();
    }

    @Test
    void groupNameInGrid() {
        assertEquals("2Д/24-1", FgosScheduleParser.gridName("2Д1-НН-9.24"));
        assertEquals("2Р/24-1", FgosScheduleParser.gridName("2Р1-НН-9.24"));
        assertEquals("что-то другое", FgosScheduleParser.gridName("что-то другое"));
    }

    @Test
    void journalOfFirstGroupUsesItsPlan() throws Exception {
        Workbook journal = generate("2Р1-НН-9.24");

        // 13 предметов по 2 листа, как в образце 2Р1
        assertEquals(26, journal.getNumberOfSheets());
        assertEquals("ОГСЭ.03 Психология общения", cell(journal.getSheetAt(0), 4));
        assertEquals("МДК.08.02 Графический дизайн и мультимедиа", cell(journal.getSheetAt(24), 4));
    }

    @Test
    void journalOfSecondGroupUsesSecondPlanAndGrid() throws Exception {
        Workbook journal = generate("2Д1-НН-9.24");

        // 13 предметов дизайнеров, а не программистов
        assertEquals(26, journal.getNumberOfSheets());
        Sheet design = journal.getSheetAt(24);
        assertEquals("МДК.05.01 Коммуникационный дизайн", cell(design, 4));
        assertEquals("Юник А.В.", cell(design, 6));

        // Психология у 2Д/24-1 по четвергам с 15.01.2026, 22 занятия (как в образце)
        Sheet psychology = journal.getSheetAt(0);
        assertEquals("ОГСЭ.03 Психология общения", cell(psychology, 4));
        assertEquals(LocalDate.of(2026, 1, 15), date(psychology, 3));
        assertEquals(LocalDate.of(2026, 6, 11), date(psychology, 3 + 21));
    }

    // Дата в строке заголовков дат (строка 10, номер 9 с нуля)
    private LocalDate date(Sheet sheet, int column) {
        return sheet.getRow(9).getCell(column).getLocalDateTimeCellValue().toLocalDate();
    }

    // Тема занятия на листе учёта: строка 9 (номер 8 с нуля) — первое занятие, столбец C
    private String topic(Sheet lessons, int lesson) {
        return lessons.getRow(8 + lesson).getCell(2).getStringCellValue();
    }

    @Test
    void eachGroupTakesTopicsFromItsOwnSection() throws Exception {
        // Психология есть и в разделе "Разработка игр", и в разделе "Дизайн"
        Sheet programmers = generate("2Р1-НН-9.24").getSheetAt(1);
        Sheet designers = generate("2Д1-НН-9.24").getSheetAt(1);

        assertEquals("Тема 1. Введение в учебную дисциплину", topic(programmers, 0));
        assertEquals("Введение в дисциплину", topic(designers, 0));
    }

    @Test
    void englishOfDesignersHasBothTopics() throws Exception {
        // В плане: "Тема 1.3 | Содержание учебного материала | 44", ниже пункты 12 + 10 + 10 ...
        // 44 — это уже сумма за тему, поэтому на 44 занятия хватает обеих тем
        Sheet english = generate("2Д1-НН-9.24").getSheetAt(3);

        assertEquals("Тема 1.3. Изобразительное искусство", topic(english, 21));
        assertEquals("Тема 1.4. Одежда и мода", topic(english, 22));
    }

    @Test
    void totalHoursIsSavedAsNumber() throws Exception {
        // Формула итога посчитана заранее: значение видно и там, где формулы не считаются
        Sheet psychology = generate("2Р1-НН-9.24").getSheetAt(1);
        Row total = psychology.getRow(8 + 22);

        assertEquals("Всего кол-во часов:", total.getCell(2).getStringCellValue());
        assertEquals(44.0, total.getCell(3).getNumericCellValue());
    }

    @Test
    void enrolledStudentGetsGradeAndGrayBeforeOrder() throws Exception {
        // Тихомиров зачислен 16.04.2026: до этой даты клетки серые, итоговая оценка есть
        Sheet english = generate("2Д1-НН-9.24").getSheetAt(2);
        Row row = null;
        for (int r = 10; r <= english.getLastRowNum(); r++) {
            Row candidate = english.getRow(r);
            if (candidate != null && candidate.getCell(2) != null
                    && candidate.getCell(2).getStringCellValue().startsWith("Тихомиров")) {
                row = candidate;
            }
        }
        assertNotNull(row);
        // У Тихомирова 3-й приказ: 01.04 (два отчисления), потом его зачисление 16.04
        assertEquals("Тихомиров Савелий Ильич 3", row.getCell(2).getStringCellValue());

        int dates = 0;
        while (english.getRow(9).getCell(3 + dates) != null
                && english.getRow(9).getCell(3 + dates).getCellType() == CellType.NUMERIC) {
            dates++;
        }
        assertTrue(isGray(row.getCell(3)));               // 12.01 — ещё не в группе
        assertFalse(isGray(row.getCell(3 + dates - 1)));  // июнь — уже учится
        assertEquals("н/а", row.getCell(3 + dates + 1).getStringCellValue()); // в LXP 2 = не аттестован
    }

    private boolean isGray(Cell cell) {
        return cell.getCellStyle().getFillPattern() == FillPatternType.SOLID_FOREGROUND;
    }
}
