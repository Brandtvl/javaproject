package ru.practice.journal.parser;

import org.junit.jupiter.api.Test;
import ru.practice.journal.model.AcademicPerformance;
import ru.practice.journal.model.ExamGrade;

import java.io.InputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AcademicPerformanceParserTest {

    private static final String GROUP = "2Р1-НН-9.24";

    // Открывает настоящий файл из src/test/resources
    private InputStream openRealFile() {
        InputStream in = getClass().getResourceAsStream("/academic_performance.xlsx");
        assertNotNull(in, "нет файла academic_performance.xlsx в src/test/resources");
        return in;
    }

    private AcademicPerformance readRealFile() throws Exception {
        return new AcademicPerformanceParser().parse(openRealFile(), GROUP);
    }

    @Test
    void readsGroups() throws Exception {
        List<String> groups = new AcademicPerformanceParser().readGroups(openRealFile());

        assertEquals(List.of("2П1-НН-9.24", "2Р1-НН-9.24"), groups);
    }

    @Test
    void readsSubjectsOfGroup() throws Exception {
        AcademicPerformance result = readRealFile();
        List<String> subjects = result.getSubjects();

        assertEquals(GROUP, result.getGroup());
        assertEquals(14, subjects.size());
        assertTrue(subjects.contains("ОГСЭ.03 Психология общения"));
        assertTrue(subjects.contains("ОП.10 Численные методы"));
        // пробел в конце названия в файле убран
        assertTrue(subjects.contains("МДК.05.01 Проектирование и дизайн информационных систем"));
        // предмет только второй группы 2П1 во вкладки не попал
        assertFalse(subjects.contains("МДК.01.01 Разработка программных модулей"));
        // "отчислен" это не предмет
        assertFalse(subjects.contains("отчислен"));
    }

    @Test
    void simpleGrade() throws Exception {
        AcademicPerformance result = readRealFile();

        assertEquals(5, result.getExamGrade("Мамонтов Елеазар Артемьевич", "ОГСЭ.05 Физическая культура"));
    }

    @Test
    void cellWithTwoSubjectsGivesGradeToBoth() throws Exception {
        AcademicPerformance result = readRealFile();
        String fio = "Епифанцев Терентий Лукьянович";

        // "XML технологии" -> "ОП.10 Численные методы\nОП.11 Компьютерные сети", оценка 3
        assertEquals(3, result.getExamGrade(fio, "ОП.10 Численные методы"));
        assertEquals(3, result.getExamGrade(fio, "ОП.11 Компьютерные сети"));
    }

    @Test
    void twoCoursesForOneSubjectGiveRoundedAverage() throws Exception {
        AcademicPerformance result = readRealFile();
        String subject = "МДК.05.01 Проектирование и дизайн информационных систем";

        // JavaScript DOM = 4, Node.js = 2 -> среднее 3
        assertEquals(3, result.getExamGrade("Епифанцев Терентий Лукьянович", subject));
        // 3 и 2 -> 2.5 -> округляем до 3
        assertEquals(3, result.getExamGrade("Верещагин Пантелеймон Прокофьевич", subject));
    }

    @Test
    void expelledWithoutGradeAreSkipped() throws Exception {
        AcademicPerformance result = readRealFile();

        for (ExamGrade g : result.getGrades()) {
            assertFalse(g.getFio().startsWith("Кузнецов"));
            assertFalse(g.getFio().startsWith("Домрачев"));
        }
        assertNull(result.getExamGrade("Кузнецов Кузьма Егорович", "ОП.10 Численные методы"));
    }

    @Test
    void otherGroupGivesNothing() throws Exception {
        AcademicPerformance result = new AcademicPerformanceParser().parse(openRealFile(), "НЕТ-ТАКОЙ-ГРУППЫ");

        assertEquals(0, result.getSubjects().size());
        assertEquals(0, result.getGrades().size());
    }
}
