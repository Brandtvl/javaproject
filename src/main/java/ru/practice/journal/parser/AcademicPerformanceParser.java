package ru.practice.journal.parser;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import ru.practice.journal.model.AcademicPerformance;
import ru.practice.journal.model.ExamGrade;
import ru.practice.journal.repository.SubjectRepository;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

// Чтение academic_performance (xlsx, выгрузка LXP).
//
// Один лист "Отчет", первая строка = заголовки, дальше одна строка = одна оценка.
//
// Выгрузки бывают разные: в одной 8 столбцов, в другой 24, и стоят они в разном порядке.
// Поэтому столбцы ищем не по букве (A, B, E...), а по НАЗВАНИЮ в первой строке.
// Для каждого столбца есть список вариантов названия (см. константы ниже).
// Если появится выгрузка с новым названием — достаточно дописать его в список.
//
// Особенности файла:
//   - в "Группа ФГОС" бывает две группы через пробел: "2Р1-НН-9.24 2П1-НН-9.24"
//     (это студенты, которые учатся в двух группах сразу);
//   - в "Дисциплина ФГОС" бывает два предмета через перенос строки;
//   - у отчисленных вместо предмета написано "отчислен", а оценки нет;
//   - в конце есть пустые строки;
//   - в новой выгрузке нет "Группы ФГОС" (там только группа LXP вида "2Д/24")
//     и нет "Дисциплины ФГОС" (там название курса LXP).
//     Тогда берём все строки: оценку студенту всё равно ищем по его ФИО.
public class AcademicPerformanceParser {

    // Варианты названий столбцов. Порядок важен: сначала ищем первый вариант.
    private static final String[] LAST_NAME = {"Фамилия студента", "Фамилия"};
    private static final String[] FIRST_NAME = {"Имя студента", "Имя"};
    private static final String[] MIDDLE_NAME = {"Отчество студента", "Отчество"};
    private static final String[] GROUP_FGOS = {"Группа ФГОС"};
    private static final String[] GROUP_LXP = {"Группа"};
    private static final String[] SUBJECT = {"Дисциплина ФГОС", "Название дисциплины"};
    private static final String[] GRADE = {"Конечные баллы (5-зн система)", "Конечные баллы"};

    private static final String FILE_NAME = "успеваемости"; // для текста ошибок
    private static final String SHEET = "Отчет";

    // Превращает любую клетку в текст (число 4 -> "4", пустая -> "")
    private final DataFormatter formatter = new DataFormatter();

    // Справочник предметов: переводит название курса LXP в предмет ФГОС.
    // Может быть null — тогда названия оставляем как в файле.
    private final SubjectRepository subjectRepository;

    public AcademicPerformanceParser() {
        this(null);
    }

    public AcademicPerformanceParser(SubjectRepository subjectRepository) {
        this.subjectRepository = subjectRepository;
    }

    // Читает файл и возвращает предметы и оценки нужной группы
    public AcademicPerformance parse(InputStream in, String groupName) throws IOException {
        TreeSet<String> subjects = new TreeSet<>(); // TreeSet: без повторов и по алфавиту
        List<ExamGrade> grades = new ArrayList<>();

        try (Workbook workbook = OfficeFiles.openExcel(in, FILE_NAME)) {
            Sheet sheet = OfficeFiles.sheet(workbook, SHEET, FILE_NAME);
            Row header = sheet.getRow(0);

            // Номера нужных столбцов (A = 0). Если столбца нет — понятная ошибка
            int lastName = column(header, LAST_NAME);
            int firstName = column(header, FIRST_NAME);
            int middleName = column(header, MIDDLE_NAME);
            int subjectColumn = column(header, SUBJECT);
            int gradeColumn = column(header, GRADE);
            // Группы ФГОС может не быть: -1 = "столбца нет, берём все строки"
            int groupColumn = findColumn(header, GROUP_FGOS);

            for (Row row : sheet) {
                if (row.getRowNum() == 0) {
                    continue; // строка заголовков
                }

                String gradeText = text(row, gradeColumn);
                if (gradeText.isEmpty()) {
                    continue; // пустая строка или отчисленный без оценки
                }

                String group = groupColumn == -1 ? groupName : text(row, groupColumn);
                if (!group.contains(groupName)) {
                    continue; // чужая группа
                }

                String fio = text(row, lastName) + " " + text(row, firstName) + " " + text(row, middleName);
                int grade = toGrade(gradeText, row);

                // В одной клетке может быть несколько предметов, по одному на строку
                for (String subject : text(row, subjectColumn).split("\n")) {
                    subject = toFgosName(subject.trim());
                    grades.add(new ExamGrade(fio, subject, grade));

                    // Предметы берём только у тех, кто учится в одной нашей группе.
                    // У студентов из двух групп ("2Р1-НН-9.24 2П1-НН-9.24")
                    // есть и предметы второй группы, они не нужны.
                    if (group.equals(groupName)) {
                        subjects.add(subject);
                    }
                }
            }
        }

        return new AcademicPerformance(groupName, new ArrayList<>(subjects), grades);
    }

    // Все номера групп из файла (чтобы показать их списком на сайте).
    // Берём "Группу ФГОС", а если её нет — группу LXP ("2Д/24").
    public List<String> readGroups(InputStream in) throws IOException {
        TreeSet<String> groups = new TreeSet<>();

        try (Workbook workbook = OfficeFiles.openExcel(in, FILE_NAME)) {
            Sheet sheet = OfficeFiles.sheet(workbook, SHEET, FILE_NAME);
            Row header = sheet.getRow(0);

            int groupColumn = findColumn(header, GROUP_FGOS);
            if (groupColumn == -1) {
                groupColumn = column(header, GROUP_LXP);
            }

            for (Row row : sheet) {
                if (row.getRowNum() == 0) {
                    continue;
                }
                // "2Р1-НН-9.24 2П1-НН-9.24" -> две группы
                for (String group : text(row, groupColumn).split(" ")) {
                    if (!group.isEmpty()) {
                        groups.add(group);
                    }
                }
            }
        }

        return new ArrayList<>(groups);
    }

    // В выгрузке на одну группу вместо предмета ФГОС стоит курс LXP
    // ("Английский язык, уровень А2"). Без перевода в ФГОС оценки не найдутся в журнале.
    private String toFgosName(String subject) {
        if (subjectRepository == null) {
            return subject;
        }
        String fgosName = subjectRepository.findFgosNameByLxpCourse(subject);
        return fgosName != null ? fgosName : subject;
    }

    // Номер столбца по названию. Если столбца нет — понятная ошибка с вариантами названия
    private int column(Row header, String[] titles) {
        int column = findColumn(header, titles);
        if (column == -1) {
            throw new BadFileException("В файле " + FILE_NAME + " на листе «" + SHEET
                    + "» нет столбца «" + String.join("» или «", titles) + "»");
        }
        return column;
    }

    // Ищет в строке заголовков столбец с одним из названий (регистр букв не важен).
    // Варианты проверяем по очереди: сначала первый во всех столбцах, потом второй и т.д.
    // Не нашли — возвращаем -1.
    private int findColumn(Row header, String[] titles) {
        if (header == null) {
            return -1;
        }
        for (String title : titles) {
            for (int i = 0; i < header.getLastCellNum(); i++) {
                if (text(header, i).equalsIgnoreCase(title)) {
                    return i;
                }
            }
        }
        return -1;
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
