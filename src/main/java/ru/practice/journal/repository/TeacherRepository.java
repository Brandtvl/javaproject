package ru.practice.journal.repository;

import ru.practice.journal.model.Teacher;

import java.util.ArrayList;
import java.util.List;

// "База данных" преподавателей: обычный список в памяти.
// При запуске сервера в нём уже есть все преподаватели из образца журнала.
// Новые преподаватели добавляются через сайт (страница teachers.html).
// После перезапуска сервера добавленные с сайта пропадают — это нормально для учебного проекта.
public class TeacherRepository {

    private final List<Teacher> teachers = new ArrayList<>();

    public TeacherRepository() {
        // Все преподаватели из образца журнала (предметы — названия по ФГОС)
        add(new Teacher("Курицына К.Е.", "ОГСЭ.03 Психология общения"));
        add(new Teacher("Поташенкова Т.А.", "ОГСЭ.04 Иностранный язык в профессиональной деятельности"));
        add(new Teacher("Меркулова Ю.А.", "ОГСЭ.04 Иностранный язык в профессиональной деятельности"));
        add(new Teacher("Капущак А.Е.", "ОГСЭ.05 Физическая культура"));
        add(new Teacher("Калинина В.Н.", "ЕН003 Теория вероятностей и математическая статистика"));
        add(new Teacher("Юлин А.А.", "ОП.04 Основы алгоритмизации и программирования"));
        add(new Teacher("Калинина К.Е.", "ОП.10 Численные методы"));
        add(new Teacher("Калинина К.Е.", "ОП.11 Компьютерные сети"));
        add(new Teacher("Надежин И.Н.", "ОП.15 Методология управления проектами"));
        add(new Teacher("Хоменко Е.С.", "МДК.05.01 Проектирование и дизайн информационных систем"));
        add(new Teacher("Гуськов Д.А.", "МДК.05.02 Разработка кода информационных систем"));
        add(new Teacher("Максаков М.А.", "МДК.05.03 Тестирование информационных систем"));
        add(new Teacher("Богатов А.А.", "МДК.08.01 Проектирование и разработка интерфейсов пользователя"));
        add(new Teacher("Царева Ю.Е.", "МДК.08.02 Графический дизайн и мультимедиа"));

        // Преподаватели из образца журнала группы 2Д1-НН-9.24
        // (психология, английский и физкультура у неё те же, что выше)
        add(new Teacher("Юлин А.А.", "ЕН.03 Информационное обеспечение профессиональной деятельности"));
        add(new Teacher("Царева Ю.Е.", "ОП.03 Рисунок с основами перспективы"));
        add(new Teacher("Царева Ю.Е.", "ОП.04 Живопись с основами цветоведения"));
        add(new Teacher("Андреянов А.В.", "ОП.05 История дизайна"));
        add(new Teacher("Хоменко Е.С.", "ОП.08 Начертательная геометрия"));
        add(new Teacher("Юник А.В.", "ОП.09 Стилистика в проектировании средового дизайна"));
        add(new Teacher("Юник А.В.", "МДК.01.01. Основы дизайна и средового проектирования"));
        add(new Teacher("Фоджо В.С.", "МДК.01.02 Основы проектной и компьютерной графики"));
        add(new Teacher("Фоджо В.С.", "МДК.02.01 Выполнение дизайнерских проектов в материале"));
        add(new Teacher("Юник А.В.", "МДК.05.01 Коммуникационный дизайн"));
    }

    // Все преподаватели
    public List<Teacher> findAll() {
        return teachers;
    }

    // Добавить преподавателя
    public void add(Teacher teacher) {
        teachers.add(teacher);
    }

    // Удалить преподавателя. Возвращает true, если что-то удалили
    public boolean delete(String fio, String subject) {
        for (int i = 0; i < teachers.size(); i++) {
            Teacher t = teachers.get(i);
            if (t.getFio().equals(fio) && t.getSubject().equals(subject)) {
                teachers.remove(i);
                return true;
            }
        }
        return false;
    }

    // Есть ли у предмета хотя бы один преподаватель
    public boolean hasSubject(String subject) {
        for (Teacher t : teachers) {
            if (t.getSubject().equals(subject)) {
                return true;
            }
        }
        return false;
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
