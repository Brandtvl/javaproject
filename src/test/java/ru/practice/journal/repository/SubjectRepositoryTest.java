package ru.practice.journal.repository;

import org.junit.jupiter.api.Test;
import ru.practice.journal.model.Subject;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SubjectRepositoryTest {

    @Test
    void filledWith14Subjects() {
        // 13 предметов, у физкультуры два вторых названия ("Физ-ра" и "Физкультура")
        assertEquals(14, new SubjectRepository().findAll().size());
    }

    @Test
    void otherNameGivesFgosName() {
        SubjectRepository repository = new SubjectRepository();
        assertEquals("ОГСЭ.05 Физическая культура", repository.findFgosName("Физ-ра"));
        assertEquals("ОГСЭ.04 Иностранный язык в профессиональной деятельности",
                repository.findFgosName("Английский язык"));
        assertEquals("ОП.10 Численные методы", repository.findFgosName("Численные методы"));
    }

    @Test
    void fgosNameGivesItself() {
        SubjectRepository repository = new SubjectRepository();
        assertEquals("ОП.10 Численные методы", repository.findFgosName("ОП.10 Численные методы"));
    }

    @Test
    void unknownNameGivesNull() {
        assertNull(new SubjectRepository().findFgosName("Химия"));
    }

    @Test
    void addAndDelete() {
        SubjectRepository repository = new SubjectRepository();
        repository.add(new Subject("ОП.12 Базы данных", "БД"));
        assertTrue(repository.exists("ОП.12 Базы данных"));
        assertEquals("ОП.12 Базы данных", repository.findFgosName("БД"));

        assertTrue(repository.delete("ОП.12 Базы данных"));
        assertFalse(repository.exists("ОП.12 Базы данных"));
        assertEquals(14, repository.findAll().size());
    }
}
