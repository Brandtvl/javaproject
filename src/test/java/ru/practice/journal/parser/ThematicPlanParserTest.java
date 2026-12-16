package ru.practice.journal.parser;

import org.junit.jupiter.api.Test;
import ru.practice.journal.model.SubjectSchedule;
import ru.practice.journal.model.Topic;
import ru.practice.journal.repository.SubjectRepository;
import org.apache.poi.xwpf.usermodel.XWPFDocument;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class ThematicPlanParserTest {

    private final SubjectRepository subjects = new SubjectRepository();

    private Map<String, List<Topic>> readRealFile() throws Exception {
        InputStream in = getClass().getResourceAsStream("/thematic_plan.docx");
        assertNotNull(in, "нет файла thematic_plan.docx в src/test/resources");
        return new ThematicPlanParser(subjects).parse(in);
    }

    private List<Topic> topics(String subject) throws Exception {
        List<Topic> topics = readRealFile().get(subject);
        assertNotNull(topics, "нет плана по предмету " + subject);
        return topics;
    }

    private int sumHours(List<Topic> topics) {
        int sum = 0;
        for (Topic t : topics) {
            sum += t.getHours();
        }
        return sum;
    }

    @Test
    void allSubjectsFoundByFgosName() throws Exception {
        Map<String, List<Topic>> plans = readRealFile();

        assertEquals(13, plans.size());
        for (String subject : plans.keySet()) {
            // каждый заголовок из файла сопоставился с предметом из справочника
            assertEquals(subject, subjects.findFgosName(subject), subject);
        }
    }

    @Test
    void codesWrittenDifferently() {
        ThematicPlanParser parser = new ThematicPlanParser(subjects);

        assertEquals("ОГСЭ.04 Иностранный язык в профессиональной деятельности",
                parser.findSubject("Тематический план и содержание учебной дисциплины ОГСЭ 04. Иностранный язык в профессиональной деятельности"));
        assertEquals("ЕН003 Теория вероятностей и математическая статистика",
                parser.findSubject("Тематический план и содержание учебной дисциплины ЕН.03 Теория вероятностей и математическая статистика"));
    }

    @Test
    void psychologyTopics() throws Exception {
        List<Topic> topics = topics("ОГСЭ.03 Психология общения");

        assertEquals(8, topics.size()); // таблица разорвана на две, темы из обеих
        assertEquals("Тема 1. Введение в учебную дисциплину", topics.get(0).getTitle());
        assertEquals(6, topics.get(0).getHours()); // 4 ч теории + 2 ч практики
        assertEquals("Тема 4. Перцептивная функция общения", topics.get(3).getTitle()); // добавили пробел
        assertEquals(44, sumHours(topics));
    }

    @Test
    void englishOnlySecondSemester() throws Exception {
        List<Topic> topics = topics("ОГСЭ.04 Иностранный язык в профессиональной деятельности");

        assertEquals(2, topics.size());
        assertEquals("Тема 4. Путешествие. Поездка за границу", topics.get(0).getTitle());
        assertEquals(52, topics.get(0).getHours());
        assertEquals(36, topics.get(1).getHours());
    }

    @Test
    void physicalEducationTakesHoursFromSection() throws Exception {
        List<Topic> topics = topics("ОГСЭ.05 Физическая культура");

        assertEquals(2, topics.size());
        assertEquals(20, topics.get(0).getHours());
        assertEquals("Раздел 3. Легкоатлетическая гимнастика", topics.get(1).getSection());
        assertEquals(24, topics.get(1).getHours());
    }

    @Test
    void mdkTakesHoursFromContentRow() throws Exception {
        List<Topic> topics = topics("МДК.05.01 Проектирование и дизайн информационных систем");

        assertEquals(2, topics.size());
        assertEquals(58, topics.get(0).getHours());
        assertEquals(30, topics.get(1).getHours());
    }

    @Test
    void hoursMatchFgosExceptTwo() throws Exception {
        Map<String, List<Topic>> plans = readRealFile();
        List<SubjectSchedule> schedule = new FgosScheduleParser(subjects)
                .parse(getClass().getResourceAsStream("/fgos_schedule.xlsx"));

        List<String> different = new ArrayList<>();
        for (String subject : plans.keySet()) {
            SubjectSchedule s = FgosScheduleParser.find(schedule, subject);
            if (sumHours(plans.get(subject)) != s.getTotalHours()) {
                different.add(subject);
            }
        }

        // в планах этих двух предметов 40 и 42 часа вместо 44
        assertEquals(List.of("ОП.10 Численные методы", "ОП.11 Компьютерные сети"), different);
        assertEquals(40, sumHours(plans.get("ОП.10 Численные методы")));
        assertEquals(42, sumHours(plans.get("ОП.11 Компьютерные сети")));
    }

    @Test
    void toLessonsRepeatsTopicAndAddsExamPreparation() {
        List<Topic> topics = List.of(new Topic(null, "А", 4), new Topic(null, "Б", 2));

        assertEquals(List.of("А", "А", "Б", "Подготовка к экзамену", "Подготовка к экзамену"),
                ThematicPlanParser.toLessons(topics, 5));
        assertEquals(List.of("А", "А"), ThematicPlanParser.toLessons(topics, 2)); // лишние темы отрезаем
    }

    @Test
    void lessonsForRealSubject() throws Exception {
        List<String> lessons = ThematicPlanParser.toLessons(topics("ОП.10 Численные методы"), 23);

        assertEquals(23, lessons.size()); // столько дат в расписании
        assertEquals("Тема 1. Элементы теории погрешностей", lessons.get(0));
        assertEquals("Тема 6. Численное решение обыкновенных дифференциальных уравнений", lessons.get(19));
        assertEquals("Подготовка к экзамену", lessons.get(20)); // тем на 20 занятий, ещё 3 - подготовка
        assertEquals("Подготовка к экзамену", lessons.get(22));
    }
    @Test
    void unmatchedSubjectIsRecorded() {
        ThematicPlanParser parser = new ThematicPlanParser(subjects);

        String title = "Тематический план и содержание учебной дисциплины Несуществующий предмет";

        assertEquals(title, parser.findSubject(title));
        assertEquals(List.of(title), parser.getUnmatchedSubjects());
    }
}
