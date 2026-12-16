package ru.practice.journal.parser;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import ru.practice.journal.model.AcademicPerformance;
import ru.practice.journal.model.ExamGrade;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

// Чтение academic_performance (xlsx, выгрузка LXP).
//
// Один лист "Отчет", первая строка = заголовки, дальше одна строка = одна оценка:
//   A Фамилия | B Имя | C Отчество | D Группа (LXP) | E Группа ФГОС |
//   F Название дисциплины LXP | G Дисциплина ФГОС | H Конечные баллы (5-зн система)
//
// Особенности файла:
//   - в "Группа ФГОС" бывает две группы через пробел: "2Р1-НН-9.24 2П1-НН-9.24"
//     (это студенты, которые учатся в двух группах сразу);
//   - в "Дисциплина ФГОС" бывает два предмета через перенос строки;
//   - у отчисленных вместо предмета написано "отчислен", а оценки нет;
//   - в конце есть пустые строки.
public class AcademicPerformanceParser {

    // Номера столбцов (считаем с нуля: A = 0)
    private static final int LAST_NAME = 0;
    private static final int FIRST_NAME = 1;
    private static final int MIDDLE_NAME = 2;
    private static final int GROUP_FGOS = 4;
    private static final int SUBJECT_FGOS = 6;
    private static final int GRADE = 7;

    private static final String FILE_NAME = "успеваемости"; // для текста ошибок
    private static final String SHEET = "Отчет";

    // Превращает любую клетку в текст (число 4 -> "4", пустая -> "")
    private final DataFormatter formatter = new DataFormatter();

    // Читает файл и возвращает предметы и оценки нужной группы
    public AcademicPerformance parse(InputStream in, String groupName) throws IOException {
        TreeSet<String> subjects = new TreeSet<>(); // TreeSet: без повторов и по алфавиту
        List<ExamGrade> grades = new ArrayList<>();

        try (Workbook workbook = OfficeFiles.openExcel(in, FILE_NAME)) {
            Sheet sheet = reportSheet(workbook);

            for (Row row : sheet) {
                if (row.getRowNum() == 0) {
                    continue; // строка заголовков
                }

                String group = text(row, GROUP_FGOS);
                String gradeText = text(row, GRADE);

                if (!group.contains(groupName) || gradeText.isEmpty()) {
                    continue; // чужая группа, пустая строка или отчисленный без оценки
                }

                String fio = text(row, LAST_NAME) + " " + text(row, FIRST_NAME) + " " + text(row, MIDDLE_NAME);
                int grade = toGrade(gradeText, row);

                // В одной клетке может быть несколько предметов, по одному на строку
                for (String subject : text(row, SUBJECT_FGOS).split("\n")) {
                    subject = subject.trim();
                    grades.add(new ExamGrade(fio, subject, grade));

                    // Предметы журнала берём только у тех, кто учится в одной нашей группе.
                    // У студентов из двух групп ("2Р1-НН-9.24 2П1-НН-9.24")
                    // есть и предметы второй группы, во вкладки они не нужны.
                    if (group.equals(groupName)) {
                        subjects.add(subject);
                    }
                }
            }
        }

        return new AcademicPerformance(groupName, new ArrayList<>(subjects), grades);
    }

    // Все номера групп ФГОС из файла (например, чтобы показать их списком на сайте)
    public List<String> readGroups(InputStream in) throws IOException {
        TreeSet<String> groups = new TreeSet<>();

        try (Workbook workbook = OfficeFiles.openExcel(in, FILE_NAME)) {
            Sheet sheet = reportSheet(workbook);

            for (Row row : sheet) {
                if (row.getRowNum() == 0) {
                    continue;
                }
                // "2Р1-НН-9.24 2П1-НН-9.24" -> две группы
                for (String group : text(row, GROUP_FGOS).split(" ")) {
                    if (!group.isEmpty()) {
                        groups.add(group);
                    }
                }
            }
        }

        return new ArrayList<>(groups);
    }

    // Лист "Отчет" с проверкой заголовков нужных столбцов.
    // Если столбцы переставили или удалили, лучше сразу сказать об этом,
    // чем молча прочитать не те данные.
    private Sheet reportSheet(Workbook workbook) {
        Sheet sheet = OfficeFiles.sheet(workbook, SHEET, FILE_NAME);
        Row header = sheet.getRow(0);
        checkHeader(header, GROUP_FGOS, "Группа ФГОС");
        checkHeader(header, SUBJECT_FGOS, "Дисциплина ФГОС");
        checkHeader(header, GRADE, "Конечные баллы");
        return sheet;
    }

    // В первой строке в столбце column должен быть заголовок, который начинается с title
    private void checkHeader(Row header, int column, String title) {
        if (header == null || !text(header, column).startsWith(title)) {
            char letter = (char) ('A' + column); // 6 -> 'G'
            throw new BadFileException("В файле " + FILE_NAME + " на листе «" + SHEET
                    + "» нет столбца «" + title + "» (ожидаем его в столбце " + letter + ")");
        }
    }

    // "4" -> 4. Если в клетке оценки не число — понятная ошибка с номером строки
    private int toGrade(String text, Row row) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            throw new BadFileException("В файле " + FILE_NAME + " в строке " + (row.getRowNum() + 1)
                    + " оценка «" + text + "» — не число");
        }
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
