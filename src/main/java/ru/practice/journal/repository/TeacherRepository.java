package ru.practice.journal.repository;

import ru.practice.journal.model.Teacher;

import java.util.ArrayList;
import java.util.List;

// "База данных" преподавателей: обычный список в памяти.
// При запуске сервера в нём уже есть все преподаватели из образца журнала.
// Новые преподаватели добавляются через сайт (страница teachers.html).
// После перезапуска сервера добавленные с сайта пропадают — это нормально для учебного проекта.
public class TeacherRepository {

    // Предметы группы 2Р1-НН-9.24, названия как в учебном плане ФГОС и academic_performance
    public static final List<String> SUBJECTS = List.of(
            "ОГСЭ.03 Психология общения",
            "ОГСЭ.04 Иностранный язык в профессиональной деятельности",
            "ОГСЭ.05 Физическая культура",
            "ЕН003 Теория вероятностей и математическая статистика",
            "ОП.04 Основы алгоритмизации и программирования",
            "ОП.10 Численные методы",
            "ОП.11 Компьютерные сети",
            "ОП.15 Методология управления проектами",
            "МДК.05.01 Проектирование и дизайн информационных систем",
            "МДК.05.02 Разработка кода информационных систем",
            "МДК.05.03 Тестирование информационных систем",
            "МДК.08.01 Проектирование и разработка интерфейсов пользователя",
            "МДК.08.02 Графический дизайн и мультимедиа"
    );

    private final List<Teacher> teachers = new ArrayList<>();

    public TeacherRepository() {
        // Все преподаватели из образца журнала
        add(new Teacher("Курицына К.Е.", SUBJECTS.get(0)));
        add(new Teacher("Поташенкова Т.А.", SUBJECTS.get(1)));
        add(new Teacher("Меркулова Ю.А.", SUBJECTS.get(1)));
        add(new Teacher("Капущак А.Е.", SUBJECTS.get(2)));
        add(new Teacher("Калинина В.Н.", SUBJECTS.get(3)));
        add(new Teacher("Юлин А.А.", SUBJECTS.get(4)));
        add(new Teacher("Калинина К.Е.", SUBJECTS.get(5)));
        add(new Teacher("Калинина К.Е.", SUBJECTS.get(6)));
        add(new Teacher("Надежин И.Н.", SUBJECTS.get(7)));
        add(new Teacher("Хоменко Е.С.", SUBJECTS.get(8)));
        add(new Teacher("Гуськов Д.А.", SUBJECTS.get(9)));
        add(new Teacher("Максаков М.А.", SUBJECTS.get(10)));
        add(new Teacher("Богатов А.А.", SUBJECTS.get(11)));
        add(new Teacher("Царева Ю.Е.", SUBJECTS.get(12)));
    }

    // Все преподаватели
    public List<Teacher> findAll() {
        return teachers;
    }

    // Добавить преподавателя
    public void add(Teacher teacher) {
        teachers.add(teacher);
    }

    // Есть ли уже такой преподаватель с таким предметом
    public boolean exists(String fio, String subject) {
        for (Teacher t : teachers) {
            if (t.getFio().equals(fio) && t.getSubject().equals(subject)) {
                return true;
            }
        }
        return false;
    }

    // ФИО преподавателя для шапки журнала.
    // Если у предмета несколько преподавателей (английский), пишем через "/",
    // как в образце: "Поташенкова Т.А./Меркулова Ю.А.".
    // Если преподавателя нет, возвращаем пустую строку.
    public String findFioBySubject(String subject) {
        String result = "";
        for (Teacher t : teachers) {
            if (t.getSubject().equals(subject)) {
                if (!result.isEmpty()) {
                    result = result + "/";
                }
                result = result + t.getFio();
            }
        }
        return result;
    }
}
