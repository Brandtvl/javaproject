package ru.practice.journal;

import io.javalin.Javalin;
import ru.practice.journal.api.HealthController;
import ru.practice.journal.api.SubjectController;
import ru.practice.journal.api.TeacherController;
import ru.practice.journal.repository.SubjectRepository;
import ru.practice.journal.repository.TeacherRepository;

public class Main {

    public static void main(String[] args) {
        // Порт берём из переменной окружения PORT, если её нет, то 8080
        int port = 8080;
        String envPort = System.getenv("PORT");
        if (envPort != null && !envPort.isBlank()) {
            port = Integer.parseInt(envPort.trim());
        }

        Javalin app = createApp();
        app.start(port);
        System.out.println("Сервер запущен: http://localhost:" + port);
    }

    // Отдельный метод, чтобы в тестах можно было запустить сервер на свободном порту
    public static Javalin createApp() {
        Javalin app = Javalin.create(config -> {
            // Файлы фронта лежат в src/main/resources/public
            config.staticFiles.add("/public");
        });

        app.get("/api/health", HealthController::health);

        // Справочники в памяти: предметы и преподаватели (заполнены из образца журнала)
        SubjectRepository subjectRepository = new SubjectRepository();
        TeacherRepository teacherRepository = new TeacherRepository();

        TeacherController teachers = new TeacherController(teacherRepository, subjectRepository);
        app.get("/api/teachers", teachers::getAll);
        app.post("/api/teachers", teachers::add);
        app.delete("/api/teachers", teachers::delete);

        SubjectController subjects = new SubjectController(subjectRepository, teacherRepository);
        app.get("/api/subjects", subjects::getAll);
        app.post("/api/subjects", subjects::add);
        app.delete("/api/subjects", subjects::delete);

        return app;
    }
}
