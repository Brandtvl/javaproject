package ru.practice.journal.repository;

import org.junit.jupiter.api.Test;
import ru.practice.journal.model.Subject;
import ru.practice.journal.model.Teacher;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TeacherRepositoryTest {

    @Test
    void filledFromSampleJournal() {
        TeacherRepository repository = new TeacherRepository();
        // 13 предметов, у английского 2 преподавателя -> 14 записей
        assertEquals(14, repository.findAll().size());
    }

    @Test
    void everySubjectHasTeacher() {
        TeacherRepository repository = new TeacherRepository();
        for (Subject subject : new SubjectRepository().findAll()) {
            assertFalse(repository.findFioBySubject(subject.getFgosName()).isEmpty(), subject.getFgosName());
        }
    }

    @Test
    void twoKalininasAreDifferent() {
        TeacherRepository repository = new TeacherRepository();
        assertEquals("Калинина В.Н.",
                repository.findFioBySubject("ЕН003 Теория вероятностей и математическая статистика"));
        assertEquals("Калинина К.Е.", repository.findFioBySubject("ОП.10 Численные методы"));
        assertEquals("Калинина К.Е.", repository.findFioBySubject("ОП.11 Компьютерные сети"));
    }

    @Test
    void twoTeachersJoinedWithSlash() {
        TeacherRepository repository = new TeacherRepository();
        assertEquals("Поташенкова Т.А./Меркулова Ю.А.",
                repository.findFioBySubject("ОГСЭ.04 Иностранный язык в профессиональной деятельности"));
    }

    @Test
    void unknownSubjectGivesEmptyString() {
        TeacherRepository repository = new TeacherRepository();
        assertEquals("", repository.findFioBySubject("Нет такого предмета"));
    }

    @Test
    void addTeacher() {
        TeacherRepository repository = new TeacherRepository();
        repository.add(new Teacher("Иванова А.Б.", "ОП.10 Численные методы"));
        assertEquals(15, repository.findAll().size());
        assertTrue(repository.exists("Иванова А.Б.", "ОП.10 Численные методы"));
        assertEquals("Калинина К.Е./Иванова А.Б.", repository.findFioBySubject("ОП.10 Численные методы"));
    }

    @Test
    void deleteTeacher() {
        TeacherRepository repository = new TeacherRepository();
        assertTrue(repository.delete("Юлин А.А.", "ОП.04 Основы алгоритмизации и программирования"));
        assertEquals(13, repository.findAll().size());
        assertFalse(repository.hasSubject("ОП.04 Основы алгоритмизации и программирования"));
        // второй раз удалять уже нечего
        assertFalse(repository.delete("Юлин А.А.", "ОП.04 Основы алгоритмизации и программирования"));
    }
}
