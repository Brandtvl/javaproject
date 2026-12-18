package ru.practice.journal.repository;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import ru.practice.journal.model.Topic;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Тематические планы из 4 PDF "Комплект РП ... 54.02.01 Дизайн 2026-27" (src/test/resources/plans)
class PlanRepositoryTest {

    private static PlanRepository plans;

    // 4 PDF читаются пару секунд, поэтому один раз на все тесты
    @BeforeAll
    static void readPdfs() throws Exception {
        plans = PlanRepository.fromPdfs(List.of(
                PlanRepositoryTest.class.getResourceAsStream("/plans/ogse-en.pdf"),
                PlanRepositoryTest.class.getResourceAsStream("/plans/op.pdf"),
                PlanRepositoryTest.class.getResourceAsStream("/plans/pm.pdf"),
                PlanRepositoryTest.class.getResourceAsStream("/plans/up-pp.pdf")));
    }

    private int sum(List<Topic> topics) {
        int sum = 0;
        for (Topic t : topics) {
            sum += t.getHours();
        }
        return sum;
    }

    @Test
    void allFourFilesAreRead() {
        List<String> names = plans.getSubjects();
        // по одному предмету из каждого файла
        assertTrue(names.contains("ОГСЭ.03 ПСИХОЛОГИЯ ОБЩЕНИЯ"), names.toString());
        assertTrue(names.contains("ОП.05 История дизайна"), names.toString());
        assertTrue(names.contains("МДК 02.05 Полиграфический дизайн"), names.toString());
        assertTrue(names.contains("УП.04 Организация работы коллектива исполнителей (Учебная практика)"),
                names.toString());
        // модули ПМ сами не предметы журнала — только их МДК
        assertTrue(names.stream().noneMatch(n -> n.startsWith("ПМ")), names.toString());
    }

    @Test
    void historyOfDesignTopics() {
        // В PDF: "1.1. Древние дизайн и / реклама", "Содержание учебного материала 2"
        List<Topic> topics = plans.find("ОП.05 История дизайна", 44);
        assertEquals(14, topics.size());
        assertEquals("1.1. Древние дизайн и реклама", topics.get(0).getTitle());
        assertEquals(2, topics.get(0).getHours());
        assertEquals("2.1. Баухауз и ВХУТЕМАС", topics.get(4).getTitle());
        assertEquals(4, topics.get(4).getHours());
        assertEquals(34, sum(topics)); // как в строке "Итого 34"
    }

    @Test
    void subjectIsFoundByNameInAnyCase() {
        // В PDF заглавными буквами: "ЕН.03 ИНФОРМАЦИОННОЕ ОБЕСПЕЧЕНИЕ ..."
        List<Topic> topics = plans.find("ЕН.03 Информационное обеспечение профессиональной деятельности", 82);
        assertEquals(40, sum(topics));
        // Код в PDF записан иначе ("ОГСЭ 04."), находим всё равно
        assertEquals("ОГСЭ 04. Иностранный язык в профессиональной деятельности",
                plans.findName("ОГСЭ.04 Иностранный язык в профессиональной деятельности"));
    }

    @Test
    void semesterIsChosenByFgosHours() {
        // Физкультура идёт 6 семестров: 34, 42, 28, 40, 16, 16 ч
        assertEquals(42, sum(plans.find("ОГСЭ.05 Физическая культура", 44)));
        assertEquals(28, sum(plans.find("ОГСЭ.05 Физическая культура", 28)));
        // Английский: во 2-м семестре 84 ч, по ФГОС 88
        List<Topic> english = plans.find("ОГСЭ.04 Иностранный язык в профессиональной деятельности", 88);
        assertEquals(84, sum(english));
        assertEquals("Тема 1.3. Значение иностранного языка в освоении профессии", english.get(0).getTitle());
    }

    @Test
    void practiceIsAddedWhenItIsNotInsideTopicHours() {
        // У нейросетей "Содержание 2" + "В том числе практических 4": тема = 6 ч, всего 42 ("Итого 42")
        assertEquals(42, sum(plans.find("ОП.09 Нейросети: искусственный интеллект для дизайнера", 42)));
        // У английского практика уже внутри: "Содержание 34", "В том числе практических 32" -> 34
        assertEquals(34, plans.find("ОГСЭ.04 Иностранный язык в профессиональной деятельности", 82)
                .get(0).getHours());
    }

    @Test
    void modulesAndPractices() {
        // МДК внутри модуля: 2 семестра (28 и 40 ч)
        List<Topic> printing = plans.find("МДК.02.05 Полиграфический дизайн", 40);
        assertEquals("Тема 5.3. Специализированная полиграфия и упаковка", printing.get(0).getTitle());
        assertEquals(40, sum(printing));

        // Практика: часы стоят посреди объединённой ячейки, по 6 на тему
        List<Topic> practice = plans.find("УП.04 Организация работы коллектива исполнителей (Учебная практика)", 108);
        assertEquals(18, practice.size());
        assertEquals(108, sum(practice));
        // Слово "Промежуточная" в названии темы — не строка итогов
        assertEquals("Тема 1.12. Промежуточная защита проекта: презентация прогресса, бюджета, командной работы",
                practice.get(11).getTitle());
    }

    @Test
    void unknownSubject() {
        assertTrue(plans.find("ОП.10 Численные методы", 44).isEmpty());
        assertNull(plans.findName(""));
        assertTrue(PlanRepository.empty().find("ОП.05 История дизайна", 44).isEmpty());
    }

    @Test
    void simplifyRemovesCodeCaseAndPunctuation() {
        assertEquals("историядизайна", PlanRepository.simplify("ОП.05 История дизайна"));
        assertEquals("историядизайна", PlanRepository.simplify("ОП 05. ИСТОРИЯ  ДИЗАЙНА"));
        assertEquals("полиграфическийдизайн", PlanRepository.simplify("МДК.02.05. Полиграфический дизайн"));
        assertEquals("физкультура", PlanRepository.simplify("Физкультура")); // без кода ничего не режем
    }
}
