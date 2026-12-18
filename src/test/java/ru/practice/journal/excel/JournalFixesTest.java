package ru.practice.journal.excel;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFRichTextString;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import ru.practice.journal.repository.SubjectRepository;
import ru.practice.journal.repository.TeacherRepository;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Правки Вовы 18.12: подчёркнутая форма аттестации, н/а, текущие оценки,
// приказы внизу листа, выгрузка LXP на одну группу.
class JournalFixesTest {

    private static Workbook generate(String folder, String apFolder, String group) throws Exception {
        SubjectRepository subjects = new SubjectRepository();
        byte[] xlsx = new JournalGenerator(subjects, new TeacherRepository()).generate(
                open(folder + "/contingent.docx"),
                open(folder + "/thematic_plan.docx"),
                open(folder + "/fgos_schedule.xlsx"),
                open(apFolder + "/academic_performance.xlsx"),
                group);
        return new XSSFWorkbook(new ByteArrayInputStream(xlsx));
    }

    private static InputStream open(String name) {
        InputStream in = JournalFixesTest.class.getResourceAsStream(name);
        assertNotNull(in, "нет файла " + name);
        return in;
    }

    // Номер столбца "Экзамен / Зачет / Контрольная работа" (строка 10 Excel)
    private static int examColumn(Sheet sheet) {
        for (Cell c : sheet.getRow(9)) {
            if (c.getCellType() == CellType.STRING && c.getStringCellValue().startsWith("Экзамен")) {
                return c.getColumnIndex();
            }
        }
        throw new AssertionError("нет столбца экзамена");
    }

    // Подчёркнутый кусок заголовка экзамена
    private static String underlined(Sheet sheet) {
        XSSFRichTextString text = (XSSFRichTextString) sheet.getRow(9).getCell(examColumn(sheet))
                .getRichStringCellValue();
        for (int i = 0; i < text.numFormattingRuns(); i++) {
            XSSFFont font = text.getFontOfFormattingRun(i);
            if (font != null && font.getUnderline() != 0) {
                int start = text.getIndexOfFormattingRun(i);
                return text.getString().substring(start, start + text.getLengthOfFormattingRun(i));
            }
        }
        return "";
    }

    @Test
    void controlFormFromPlanIsUnderlined() throws Exception {
        Workbook journal = generate("", "", "2Р1-НН-9.24");
        // В "Уч планы": психология — дифзачет, ин.яз — контр, основы алгоритмизации — экз
        assertEquals("Зачет", underlined(journal.getSheet("Ж ОГСЭ.03 Психология общения")));
        assertEquals("Контрольная работа", underlined(journal.getSheetAt(2)));
        assertEquals("Экзамен", underlined(journal.getSheet("Ж ОП.04 Основы алгоритмизации и")));
    }

    @Test
    void ordersAreListedBelowTable() throws Exception {
        Sheet sheet = generate("", "", "2Р1-НН-9.24").getSheet("Ж ОГСЭ.03 Психология общения");
        // По датам: два перевода 01.04, академ 16.04, отчисление 21.04
        StringBuilder text = new StringBuilder();
        for (Row row : sheet) {
            Cell c = row.getCell(2);
            if (c != null && c.getCellType() == CellType.STRING && c.getStringCellValue().startsWith("Приказ")) {
                text.append((int) row.getCell(1).getNumericCellValue()).append(' ')
                        .append(c.getStringCellValue()).append('\n');
            }
        }
        assertEquals("1 Приказ о переводе № 202604/01/2-ФНН от 01.04.2026\n"
                + "2 Приказ о переводе № 202604/01/2-ФНН от 01.04.2026\n"
                + "3 Приказ об уходе в академический отпуск № 202604/16/1-НН от 16.04.2026\n"
                + "4 Приказ об отчислении № 202604/21/1-ФНН от 21.04.2026\n", text.toString());
        assertEquals("Прянишников Агапий Фотиевич 4", sheet.getRow(20).getCell(2).getStringCellValue());
    }

    @Test
    void oneGroupFileGetsExamGrades() throws Exception {
        // Выгрузка LXP только на 2Д1: в ней курсы LXP вместо предметов ФГОС
        Workbook journal = generate("/two_groups", "/one_group", "2Д1-НН-9.24");
        for (int i = 0; i < journal.getNumberOfSheets(); i += 2) {
            Sheet sheet = journal.getSheetAt(i);
            int exam = examColumn(sheet);
            int filled = 0;
            for (int r = 10; r <= sheet.getLastRowNum(); r++) {
                Cell c = sheet.getRow(r) == null ? null : sheet.getRow(r).getCell(exam);
                if (c != null && !c.toString().isEmpty()) {
                    filled++;
                }
            }
            assertTrue(filled >= 5, sheet.getSheetName() + ": экзамен у " + filled + " студентов");
        }
        // Предметы взяты из блока 2Д1 учебного плана
        assertEquals("Ж ЕН.03 Информационное обеспече", journal.getSheetAt(6).getSheetName());
    }

    @Test
    void currentGradesAverageEqualsFinal() {
        Random random = new Random(1);
        for (int grade = 2; grade <= 5; grade++) {
            List<Integer> marks = JournalGenerator.currentGrades(grade, 5, random);
            assertEquals(5, marks.size());
            assertEquals(grade * 5, marks.stream().mapToInt(Integer::intValue).sum());
        }
        // Одна оценка — она и есть итоговая
        assertEquals(List.of(4), JournalGenerator.currentGrades(4, 1, random));
    }
}
