package ru.practice.journal.repository;

import ru.practice.journal.model.Subject;

import java.util.ArrayList;
import java.util.List;

// "База данных" предметов: обычный список в памяти.
// При запуске в нём 13 предметов группы 2Р1-НН-9.24.
// Название по ФГОС — как в учебном плане и academic_performance,
// другое название — как в расписании.
public class SubjectRepository {

    private final List<Subject> subjects = new ArrayList<>();

    public SubjectRepository() {
        add(new Subject("ОГСЭ.03 Психология общения", "Психология общения"));
        add(new Subject("ОГСЭ.04 Иностранный язык в профессиональной деятельности", "Английский язык"));
        add(new Subject("ОГСЭ.05 Физическая культура", "Физ-ра"));
        // В недельной сетке расписания физкультура подписана так
        add(new Subject("ОГСЭ.05 Физическая культура", "Физкультура"));
        add(new Subject("ЕН003 Теория вероятностей и математическая статистика", "Теория вероятностей и математическая статистика"));
        add(new Subject("ОП.04 Основы алгоритмизации и программирования", "Основы алгоритмизации и программирования"));
        add(new Subject("ОП.10 Численные методы", "Численные методы"));
        add(new Subject("ОП.11 Компьютерные сети", "Компьютерные сети"));
        add(new Subject("ОП.15 Методология управления проектами", "Методология управления проектами"));
        add(new Subject("МДК.05.01 Проектирование и дизайн информационных систем", "Проектирование и дизайн информационных систем"));
        add(new Subject("МДК.05.02 Разработка кода информационных систем", "Разработка кода информационных систем"));
        add(new Subject("МДК.05.03 Тестирование информационных систем", "Тестирование информационных систем"));
        add(new Subject("МДК.08.01 Проектирование и разработка интерфейсов пользователя", "Проектирование и разработка интерфейсов пользователя"));
        add(new Subject("МДК.08.02 Графический дизайн и мультимедиа", "Графический дизайн и мультимедиа"));
    }

    // Все предметы
    public List<Subject> findAll() {
        return subjects;
    }

    // Добавить предмет
    public void add(Subject subject) {
        subjects.add(subject);
    }

    // Есть ли предмет с таким названием по ФГОС
    public boolean exists(String fgosName) {
        for (Subject s : subjects) {
            if (s.getFgosName().equals(fgosName)) {
                return true;
            }
        }
        return false;
    }

    // Удалить предмет по названию ФГОС. Возвращает true, если что-то удалили
    public boolean delete(String fgosName) {
        for (int i = 0; i < subjects.size(); i++) {
            if (subjects.get(i).getFgosName().equals(fgosName)) {
                subjects.remove(i);
                return true;
            }
        }
        return false;
    }

    // Сравнение названий: по любому названию (по ФГОС или другому)
    // возвращает название по ФГОС. Если такого предмета нет, возвращает null.
    // Пример: "Физ-ра" -> "ОГСЭ.05 Физическая культура"
    public String findFgosName(String anyName) {
        for (Subject s : subjects) {
            if (s.getFgosName().equals(anyName) || anyName.equals(s.getOtherName())) {
                return s.getFgosName();
            }
        }
        return null;
    }
}
