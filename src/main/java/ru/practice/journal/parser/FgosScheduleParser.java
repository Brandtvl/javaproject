package ru.practice.journal.parser;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import ru.practice.journal.model.SubjectSchedule;
import ru.practice.journal.repository.SubjectRepository;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

// Чтение расписания ФГОС (xlsx). В файле одна группа (2Р1-НН-9.24).
//
// Лист 1 "Уч планы": предметы и часы
//   A Предмет ФГОС ("ОП.10 Численные методы") | B всего часов (44) | C часов в неделю (формула) | D аттестация
//
// Лист "Расписание общее": одна строка = одна пара
//   A неделя | B день | C Дата | D Время | E Дисциплина | F Кабинет | G Преподаватель
//   Здесь предмет записан БЕЗ кода ("Численные методы"), а преподаватель только фамилией.
//   Пустые пары (нет дисциплины) и строки "осн алгоритм экз" / "... конс" пропускаем.
//
// Некоторые предметы в расписании названы иначе ("Физ-ра" вместо "ОГСЭ.05 Физическая культура").
// Такие пары названий берём из справочника предметов (SubjectRepository),
// который Валентина может поправить на странице teachers.html.
public class FgosScheduleParser {

    private static final String FILE_NAME = "расписания ФГОС"; // для текста ошибок
    private static final String PLAN_SHEET = "Уч планы";
    private static final String SCHEDULE_SHEET = "Расписание общее";

    // Лист "Уч планы"
    private static final int PLAN_SUBJECT = 0;
    private static final int PLAN_HOURS = 1;
    private static final int PLAN_HOURS_PER_WEEK = 2;

    // Лист "Расписание общее"
    private static final int DATE = 2;
    private static final int SUBJECT = 4;
    private static final int TEACHER = 6;

    private final DataFormatter formatter = new DataFormatter();

    // Справочник предметов: из него узнаём, что "Физ-ра" = "ОГСЭ.05 Физическая культура"
    private final SubjectRepository subjectRepository;

    public FgosScheduleParser(SubjectRepository subjectRepository) {
        this.subjectRepository = subjectRepository;
    }

    public List<SubjectSchedule> parse(InputStream in) throws IOException {
        List<SubjectSchedule> subjects = new ArrayList<>();

        try (Workbook workbook = OfficeFiles.openExcel(in, FILE_NAME)) {
            // 1. Предметы и часы
            for (Row row : OfficeFiles.sheet(workbook, PLAN_SHEET, FILE_NAME)) {
                // Строка предмета: в B число часов.
                // Заголовок "2ВР и 2РИ (2 курс на базе 9) | 22 | часы" тоже с числом,
                // его узнаём по слову "часы" в C.
                if (isNumber(row, PLAN_HOURS) && !text(row, PLAN_HOURS_PER_WEEK).equals("часы")) {
                    String name = text(row, PLAN_SUBJECT);
                    int hours = (int) row.getCell(PLAN_HOURS).getNumericCellValue();
                    subjects.add(new SubjectSchedule(name, hours));
                }
            }

            // 2. Даты занятий и преподаватели
            Sheet schedule = OfficeFiles.sheet(workbook, SCHEDULE_SHEET, FILE_NAME);
            for (Row row : schedule) {
                Cell dateCell = row.getCell(DATE);
                if (!isNumber(row, DATE) || !DateUtil.isCellDateFormatted(dateCell)) {
                    continue; // нет даты: заголовок или пустая строка
                }

                SubjectSchedule subject = find(subjects, toFgosName(text(row, SUBJECT)));
                if (subject == null) {
                    continue; // пустая пара, экзамен, консультация
                }

                LocalDate date = dateCell.getLocalDateTimeCellValue().toLocalDate();
                subject.addDate(date);
                if (subject.getTeacher() == null) {
                    subject.setTeacher(text(row, TEACHER));
                }
            }
        }

        return subjects;
    }

    // Ищет предмет по названию. Подходит и полное название с кодом
    // ("ОП.10 Численные методы", как в academic_performance),
    // и короткое без кода ("Численные методы", как в расписании).
    // Если не нашли, возвращает null.
    public static SubjectSchedule find(List<SubjectSchedule> subjects, String name) {
        for (SubjectSchedule s : subjects) {
            if (s.getSubject().equals(name) || withoutCode(s.getSubject()).equals(name)) {
                return s;
            }
        }
        return null;
    }

    // Название из расписания -> название по ФГОС из справочника.
    // Если в справочнике такого названия нет, оставляем как было.
    private String toFgosName(String name) {
        String fgosName = subjectRepository.findFgosName(name);
        if (fgosName == null) {
            return name;
        }
        return fgosName;
    }

    // "ОП.10 Численные методы" -> "Численные методы" (убираем всё до первого пробела)
    private static String withoutCode(String subject) {
        return subject.substring(subject.indexOf(' ') + 1);
    }

    private boolean isNumber(Row row, int column) {
        Cell cell = row.getCell(column);
        return cell != null && cell.getCellType() == CellType.NUMERIC;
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
