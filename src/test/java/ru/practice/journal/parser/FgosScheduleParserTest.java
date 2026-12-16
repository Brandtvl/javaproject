package ru.practice.journal.parser;

import org.junit.jupiter.api.Test;
import ru.practice.journal.model.Subject;
import ru.practice.journal.model.SubjectSchedule;
import ru.practice.journal.repository.SubjectRepository;

import java.io.InputStream;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FgosScheduleParserTest {

    private List<SubjectSchedule> readRealFile() throws Exception {
        return readRealFile(new SubjectRepository());
    }

    // Читает расписание с заданным справочником предметов
    private List<SubjectSchedule> readRealFile(SubjectRepository repository) throws Exception {
        InputStream in = getClass().getResourceAsStream("/fgos_schedule.xlsx");
        assertNotNull(in, "нет файла fgos_schedule.xlsx в src/test/resources");
        return new FgosScheduleParser(repository).parse(in);
    }

    private SubjectSchedule find(String name) throws Exception {
        SubjectSchedule s = FgosScheduleParser.find(readRealFile(), name);
        assertNotNull(s, "нет предмета " + name);
        return s;
    }

    @Test
    void readsAllSubjectsFromPlan() throws Exception {
        List<SubjectSchedule> subjects = readRealFile();

        assertEquals(13, subjects.size());
        assertEquals("ОГСЭ.03 Психология общения", subjects.get(0).getSubject());
        assertEquals(44, subjects.get(0).getTotalHours());
    }

    @Test
    void simpleSubject() throws Exception {
        SubjectSchedule s = find("ОГСЭ.03 Психология общения");

        assertEquals("Курицына", s.getTeacher());
        assertEquals(22, s.getPlannedLessons());
        assertEquals(22, s.getDates().size());
        assertEquals(LocalDate.of(2026, 1, 16), s.getDates().get(0));
    }

    @Test
    void otherNameInSchedule() throws Exception {
        // в расписании "Физ-ра" и "Английский язык"
        assertEquals("Капущак", find("ОГСЭ.05 Физическая культура").getTeacher());
        assertEquals(44, find("ОГСЭ.04 Иностранный язык в профессиональной деятельности").getDates().size());
    }

    @Test
    void otherNamesAreTakenFromSubjectRepository() throws Exception {
        // Меняем в справочнике второе название физкультуры: "Физ-ра" -> "Физкультура".
        // Тогда строки "Физ-ра" из расписания больше не относятся к предмету,
        // значит парсер действительно берёт пары названий из справочника, а не из кода.
        SubjectRepository repository = new SubjectRepository();
        repository.delete("ОГСЭ.05 Физическая культура");
        repository.add(new Subject("ОГСЭ.05 Физическая культура", "Физкультура"));

        SubjectSchedule pe = FgosScheduleParser.find(readRealFile(repository), "ОГСЭ.05 Физическая культура");

        assertTrue(pe.getDates().isEmpty());
        assertNull(pe.getTeacher());
    }

    @Test
    void twoLessonsInOneDayGiveTwoDates() throws Exception {
        SubjectSchedule s = find("МДК.05.02 Разработка кода информационных систем");

        assertEquals(33, s.getDates().size());
        assertEquals(21, s.getDates().stream().distinct().count());
    }

    @Test
    void examAndConsultationAreNotLessons() throws Exception {
        // "осн алгоритм экз" и "осн алгоритм конс" в даты не попали
        assertEquals(22, find("ОП.04 Основы алгоритмизации и программирования").getDates().size());
    }

    @Test
    void datesMatchHoursExceptThree() throws Exception {
        // В расписании на одно занятие больше, чем часы / 2, у трёх предметов
        assertEquals(23, find("ОП.10 Численные методы").getDates().size());
        assertEquals(23, find("МДК.05.03 Тестирование информационных систем").getDates().size());
        assertEquals(45, find("МДК.08.01 Проектирование и разработка интерфейсов пользователя").getDates().size());

        int matching = 0;
        for (SubjectSchedule s : readRealFile()) {
            if (s.getDates().size() == s.getPlannedLessons()) {
                matching++;
            }
        }
        assertEquals(10, matching);
    }

    @Test
    void allSubjectsOfAcademicPerformanceAreFound() throws Exception {
        List<SubjectSchedule> schedule = readRealFile();
        InputStream in = getClass().getResourceAsStream("/academic_performance.xlsx");
        List<String> subjects = new AcademicPerformanceParser().parse(in, "2Р1-НН-9.24").getSubjects();

        for (String subject : subjects) {
            if (subject.equals("УП.08 Учебная практика")) {
                assertNull(FgosScheduleParser.find(schedule, subject)); // практики в расписании нет
            } else {
                assertNotNull(FgosScheduleParser.find(schedule, subject), subject);
            }
        }
    }
}
