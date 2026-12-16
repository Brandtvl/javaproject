package ru.practice.journal.api;

import io.javalin.http.Context;
import ru.practice.journal.model.Teacher;
import ru.practice.journal.repository.SubjectRepository;
import ru.practice.journal.repository.TeacherRepository;

import java.util.Map;

public class TeacherController {

    private final TeacherRepository teachers;
    private final SubjectRepository subjects;

    public TeacherController(TeacherRepository teachers, SubjectRepository subjects) {
        this.teachers = teachers;
        this.subjects = subjects;
    }

    // GET /api/teachers — список всех преподавателей
    public void getAll(Context ctx) {
        ctx.json(teachers.findAll());
    }

    // POST /api/teachers — добавить преподавателя.
    // Сайт присылает JSON: {"fio": "Иванов И.И.", "subject": "ОП.10 Численные методы"}
    public void add(Context ctx) {
        Teacher teacher = ctx.bodyAsClass(Teacher.class); // Jackson превращает JSON в объект

        String fio = teacher.getFio();
        String subject = teacher.getSubject();

        // Проверки. Если что-то не так, отвечаем кодом 400 и текстом ошибки
        if (fio == null || fio.isBlank()) {
            ctx.status(400).json(Map.of("error", "Введите ФИО преподавателя"));
            return;
        }
        if (subject == null || !subjects.exists(subject)) {
            ctx.status(400).json(Map.of("error", "Выберите предмет из списка"));
            return;
        }
        fio = fio.trim();
        if (teachers.exists(fio, subject)) {
            ctx.status(400).json(Map.of("error", "Такой преподаватель уже есть"));
            return;
        }

        Teacher saved = new Teacher(fio, subject);
        teachers.add(saved);
        ctx.status(201).json(saved); // 201 = создано
    }

    // DELETE /api/teachers?fio=...&subject=... — удалить преподавателя
    public void delete(Context ctx) {
        String fio = ctx.queryParam("fio");
        String subject = ctx.queryParam("subject");

        if (fio == null || subject == null || !teachers.delete(fio, subject)) {
            ctx.status(404).json(Map.of("error", "Преподаватель не найден"));
            return;
        }
        ctx.json(Map.of("status", "ok"));
    }
}
