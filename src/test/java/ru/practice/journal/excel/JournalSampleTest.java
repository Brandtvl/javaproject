package ru.practice.journal.excel;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import ru.practice.journal.parser.ThematicPlanParser;
import ru.practice.journal.repository.SubjectRepository;
import ru.practice.journal.repository.TeacherRepository;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

// Сверка сгенерированного журнала с образцом Валентины (src/test/resources/journal_sample.xlsx).
//
// В образце и у нас листы идут в одном порядке: "Ж <предмет>", "<предмет>", ...
// Поэтому сравниваем листы по номеру, а не по имени (имена разные: у нас с кодом ФГОС).
//
// Что сверяем (это должно совпадать):
//   журнал посещаемости — преподаватель, даты, список студентов, с какой даты клетки серые;
//   учёт занятий — даты, темы, часы.
// Что НЕ сверяем (отличия допустимы, см. описание PR):
//   оценки (их ставит Валентина, итоговая берётся из academic_performance),
//   приказ (у нас в скобках после ФИО, в образце сноской внизу),
//   пометки "(перенос занятия ...)" и точки после номера темы.
class JournalSampleTest {

    private static Workbook journal;
    private static Workbook sample;

    @BeforeAll
    static void load() throws Exception {
        byte[] xlsx = new JournalGenerator(new SubjectRepository(), new TeacherRepository()).generate(
                JournalSampleTest.class.getResourceAsStream("/contingent.docx"),
                JournalSampleTest.class.getResourceAsStream("/thematic_plan.docx"),
                JournalSampleTest.class.getResourceAsStream("/fgos_schedule.xlsx"),
                JournalSampleTest.class.getResourceAsStream("/academic_performance.xlsx"),
                "2Р1-НН-9.24");
        journal = new XSSFWorkbook(new ByteArrayInputStream(xlsx));
        sample = new XSSFWorkbook(JournalSampleTest.class.getResourceAsStream("/journal_sample.xlsx"));
    }

    @Test
    void sameNumberOfSheets() {
        assertEquals(sample.getNumberOfSheets(), journal.getNumberOfSheets());
    }

    @Test
    void attendanceSheetsMatchSample() {
        for (int i = 0; i < sample.getNumberOfSheets(); i += 2) { // чётные листы — посещаемость
            Sheet our = journal.getSheetAt(i);
            Sheet their = sample.getSheetAt(i);
            String where = our.getSheetName() + ": ";

            assertEquals(text(their, 7, 4), text(our, 7, 4), where + "преподаватель (D7)");

            List<LocalDate> dates = dates(our);
            assertEquals(dates(their), dates, where + "даты");

            for (int row = 11; !text(their, row, 3).isEmpty(); row++) {
                assertEquals(fio(text(their, row, 3)), fio(text(our, row, 3)), where + "студент в строке " + row);

                // Ошибка в образце: на "Ин.яз" у Прянишникова (приказ от 21.04) клетка 23.04 не серая
                if (their.getSheetName().equals("Ж Ин.яз") && text(their, row, 3).startsWith("Прянишников")) {
                    continue;
                }
                assertEquals(firstGray(their, row, dates.size()), firstGray(our, row, dates.size()),
                        where + "с какой даты серые клетки, строка " + row);
            }
        }
    }

    @Test
    void lessonSheetsMatchSample() {
        for (int i = 1; i < sample.getNumberOfSheets(); i += 2) { // нечётные листы — учёт занятий
            Sheet our = journal.getSheetAt(i);
            Sheet their = sample.getSheetAt(i);
            String where = our.getSheetName() + ", строка ";

            List<String> ourTopics = new ArrayList<>();
            List<String> theirTopics = new ArrayList<>();
            int row = 9;
            for (; isDate(their, row, 2); row++) {
                assertEquals(date(their, row, 2), date(our, row, 2), where + row + ": дата");
                assertEquals(number(their, row, 4), number(our, row, 4), where + row + ": часы");
                addTopic(theirTopics, text(their, row, 3));
                addTopic(ourTopics, text(our, row, 3));
            }
            // Занятий столько же, сколько в образце: следующая строка у нас — уже не дата
            assertFalse(isDate(our, row, 2), where + row + ": лишнее занятие");

            // Темы идут в том же порядке. На какую дату какая тема — может немного отличаться:
            // если часов в тематическом плане меньше, чем по ФГОС, у нас в конце
            // "Подготовка к экзамену", а в образце темы растянуты на все занятия.
            assertEquals(theirTopics, ourTopics, our.getSheetName() + ": темы");
        }
    }

    // Добавляет тему в список, если она не повторяет предыдущую
    // ("Подготовку к экзамену" не считаем: в образце её нет)
    private static void addTopic(List<String> topics, String text) {
        String topic = topic(text);
        boolean same = !topics.isEmpty() && topics.get(topics.size() - 1).equals(topic);
        if (!same && !text.equals(ThematicPlanParser.EXAM_PREPARATION)) {
            topics.add(topic);
        }
    }

    // ---------- помощники ----------

    // Даты из строки 10 журнала посещаемости (столбцы с датами начинаются с D)
    private static List<LocalDate> dates(Sheet sheet) {
        List<LocalDate> dates = new ArrayList<>();
        for (int column = 4; isDate(sheet, 10, column); column++) {
            dates.add(date(sheet, 10, column));
        }
        return dates;
    }

    // Номер первой серой клетки студента (0 = первая дата) или -1, если серых нет
    private static int firstGray(Sheet sheet, int row, int dateCount) {
        for (int i = 0; i < dateCount; i++) {
            Cell cell = cell(sheet, row, 4 + i);
            if (cell != null && isGray((XSSFCellStyle) cell.getCellStyle())) {
                return i;
            }
        }
        return -1;
    }

    // Серая = залита цветом, и цвет не белый (в образце обычные клетки залиты белым FFFFFFFF,
    // а серые — цветом темы, поэтому цвет темы белым не считаем)
    private static boolean isGray(XSSFCellStyle style) {
        XSSFColor color = style.getFillForegroundColorColor();
        boolean white = color != null && !color.isThemed() && "FFFFFFFF".equals(color.getARGBHex());
        return style.getFillPattern() == FillPatternType.SOLID_FOREGROUND && !white;
    }

    // "Верещагин ... 1" (сноска в образце) и "Верещагин ... (перевод ...)" (у нас) -> "Верещагин ..."
    private static String fio(String text) {
        return text.replaceAll("\\(.*\\)", "").replaceAll("\\d+", "").trim();
    }

    // Тема без пометки о переносе, без точек и лишних пробелов:
    // "Тема 2.3. Бег (перенос занятия ...)" -> "Тема 2 3 Бег"
    private static String topic(String text) {
        return text.replaceAll("\\(перенос[^)]*\\)", "").replace(".", " ").replaceAll("\\s+", " ").trim();
    }

    // Клетка по номерам как в Excel: строка 10, столбец 4 = D10
    private static Cell cell(Sheet sheet, int excelRow, int excelColumn) {
        Row row = sheet.getRow(excelRow - 1);
        return row == null ? null : row.getCell(excelColumn - 1);
    }

    private static String text(Sheet sheet, int row, int column) {
        Cell cell = cell(sheet, row, column);
        return cell != null && cell.getCellType() == CellType.STRING ? cell.getStringCellValue().trim() : "";
    }

    private static boolean isDate(Sheet sheet, int row, int column) {
        Cell cell = cell(sheet, row, column);
        return cell != null && cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell);
    }

    private static LocalDate date(Sheet sheet, int row, int column) {
        return isDate(sheet, row, column) ? cell(sheet, row, column).getLocalDateTimeCellValue().toLocalDate() : null;
    }

    private static double number(Sheet sheet, int row, int column) {
        Cell cell = cell(sheet, row, column);
        return cell != null && cell.getCellType() == CellType.NUMERIC ? cell.getNumericCellValue() : -1;
    }
}
