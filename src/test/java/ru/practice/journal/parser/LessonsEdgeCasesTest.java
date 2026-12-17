package ru.practice.journal.parser;

import org.junit.jupiter.api.Test;
import ru.practice.journal.model.SubjectSchedule;
import ru.practice.journal.model.Topic;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

// Граничные случаи подсчёта занятий: одно занятие = 2 часа.
class LessonsEdgeCasesTest {

    // ---------- Сколько занятий по плану ФГОС ----------

    @Test
    void zeroHoursIsZeroLessons() {
        // 0 часов = 0 занятий. Генератор в этом случае берёт все даты из расписания
        // (см. JournalEdgeCasesTest.zeroHoursTakesAllDates)
        assertEquals(0, new SubjectSchedule("Предмет", 0).getPlannedLessons());
    }

    @Test
    void oddHoursRoundDown() {
        // Нечётные часы округляем вниз: неполное занятие (1 час) не считаем
        assertEquals(2, new SubjectSchedule("Предмет", 5).getPlannedLessons());
        assertEquals(0, new SubjectSchedule("Предмет", 1).getPlannedLessons());
        assertEquals(22, new SubjectSchedule("Предмет", 45).getPlannedLessons());
    }

    // ---------- Темы -> занятия ----------

    @Test
    void moreTopicsThanLessons() {
        // 5 тем по 2 часа, а занятий всего 3: берём первые 3 темы, остальные не влезают
        List<Topic> topics = List.of(
                new Topic(null, "Т1", 2), new Topic(null, "Т2", 2), new Topic(null, "Т3", 2),
                new Topic(null, "Т4", 2), new Topic(null, "Т5", 2));

        assertEquals(List.of("Т1", "Т2", "Т3"), ThematicPlanParser.toLessons(topics, 3));
    }

    @Test
    void zeroLessonsGiveEmptyList() {
        List<Topic> topics = List.of(new Topic(null, "Т1", 4));
        assertEquals(List.of(), ThematicPlanParser.toLessons(topics, 0));
    }

    @Test
    void noTopicsAllExamPreparation() {
        // Плана по предмету нет: все занятия = "Подготовка к экзамену"
        assertEquals(List.of("Подготовка к экзамену", "Подготовка к экзамену"),
                ThematicPlanParser.toLessons(List.of(), 2));
    }

    @Test
    void oddTopicHoursShareLesson() {
        // Нечётные часы бывают (история дизайна у 2Д1): темы не теряются,
        // а делят одно занятие, как в образце журнала
        List<Topic> topics = List.of(new Topic(null, "Три часа", 3), new Topic(null, "Один час", 1));

        // второе занятие делят 1 час "Три часа" и 1 час "Один час"
        assertEquals(List.of("Три часа", "Три часа\nОдин час"), ThematicPlanParser.toLessons(topics, 2));
    }
}
