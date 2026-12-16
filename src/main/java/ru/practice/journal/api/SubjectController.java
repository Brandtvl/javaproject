package ru.practice.journal.api;

import io.javalin.http.Context;
import ru.practice.journal.model.Subject;
import ru.practice.journal.repository.SubjectRepository;
import ru.practice.journal.repository.TeacherRepository;

import java.util.Map;

public class SubjectController {

    private final SubjectRepository subjects;
    private final TeacherRepository teachers;

    public SubjectController(SubjectRepository subjects, TeacherRepository teachers) {
        this.subjects = subjects;
        this.teachers = teachers;
    }

    // GET /api/subjects — список предметов (название по ФГОС + другое название)
    public void getAll(Context ctx) {
        ctx.json(subjects.findAll());
    }

    // POST /api/subjects — добавить предмет.
    // Сайт присылает JSON: {"fgosName": "ОП.12 Базы данных", "otherName": "БД"}
    public void add(Context ctx) {
        Subject subject = ctx.bodyAsClass(Subject.class);

        String fgosName = subject.getFgosName();
        String otherName = subject.getOtherName();

        if (fgosName == null || fgosName.isBlank()) {
            ctx.status(400).json(Map.of("error", "Введите название предмета по ФГОС"));
            return;
        }
        fgosName = fgosName.trim();
        if (otherName == null) {
            otherName = "";
        }
        otherName = otherName.trim();
        if (subjects.exists(fgosName)) {
            ctx.status(400).json(Map.of("error", "Такой предмет уже есть"));
            return;
        }

        Subject saved = new Subject(fgosName, otherName);
        subjects.add(saved);
        ctx.status(201).json(saved); // 201 = создано
    }

    // DELETE /api/subjects?fgosName=... — удалить предмет
    public void delete(Context ctx) {
        String fgosName = ctx.queryParam("fgosName");

        if (fgosName == null || !subjects.exists(fgosName)) {
            ctx.status(404).json(Map.of("error", "Предмет не найден"));
            return;
        }
        // Чтобы у преподавателей не остался "висящий" предмет
        if (teachers.hasSubject(fgosName)) {
            ctx.status(400).json(Map.of("error", "Сначала удалите преподавателей этого предмета"));
            return;
        }

        subjects.delete(fgosName);
        ctx.json(Map.of("status", "ok"));
    }
}
