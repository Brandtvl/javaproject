package ru.practice.journal.parser;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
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

    // Превращает любую клетку в текст (число 4 -> "4", пустая -> "")
    private final DataFormatter formatter = new DataFormatter();

    // Читает файл и возвращает предметы и оценки нужной группы
    public AcademicPerformance parse(InputStream in, String groupName) throws IOException {
        TreeSet<String> subjects = new TreeSet<>(); // TreeSet: без повторов и по алфавиту
        List<ExamGrade> grades = new ArrayList<>();

        try (Workbook workbook = new XSSFWorkbook(in)) {
            Sheet sheet = workbook.getSheetAt(0);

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
                int grade = Integer.parseInt(gradeText);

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

        try (Workbook workbook = new XSSFWorkbook(in)) {
            Sheet sheet = workbook.getSheetAt(0);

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

    // Текст клетки без пробелов по краям ("" если клетки нет)
    private String text(Row row, int column) {
        Cell cell = row.getCell(column);
        if (cell == null) {
            return "";
        }
        return formatter.formatCellValue(cell).trim();
    }
}
