package ru.practice.journal;

import ru.practice.journal.api.GroupController;
import ru.practice.journal.parser.AcademicPerformanceParser;
import io.javalin.Javalin;
import io.javalin.config.SizeUnit;
import ru.practice.journal.api.HealthController;
import ru.practice.journal.api.JournalController;
import ru.practice.journal.api.StatementController;
import ru.practice.journal.api.PlanController;
import ru.practice.journal.api.SubjectController;
import ru.practice.journal.api.TeacherController;
import ru.practice.journal.excel.JournalGenerator;
import ru.practice.journal.excel.StatementGenerator;
import ru.practice.journal.repository.SpecialtyRepository;
import ru.practice.journal.repository.SubjectRepository;
import ru.practice.journal.repository.TeacherRepository;
import ru.practice.journal.storage.PlanFileStorage;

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
        // Папка с тематическими планами: переменная окружения PLANS_DIR, иначе ./plans
        return createApp(PlanFileStorage.fromEnvironment());
    }

    // В тестах можно передать свою (временную) папку для тематических планов
    public static Javalin createApp(PlanFileStorage planStorage) {
        Javalin app = Javalin.create(config -> {
            // Файлы фронта лежат в src/main/resources/public
            config.staticFiles.add("/public");

            // Лимиты на загрузку файлов: файлы бывают по несколько МБ
            // (контингент около 1,6 МБ). Один файл до 50 МБ, все вместе до 100 МБ.
            config.jetty.multipartConfig.maxFileSize(50, SizeUnit.MB);
            config.jetty.multipartConfig.maxTotalRequestSize(100, SizeUnit.MB);
        });

        app.get("/api/health", HealthController::health);

        // Список групп из файла успеваемости
        GroupController groups = new GroupController(new AcademicPerformanceParser());
        app.post("/api/groups", groups::getAll);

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

        // Сборка журнала берёт ФИО преподавателей и названия предметов из справочников
        // и тематические планы с сервера, если в форме их не загрузили
        // Зачётные ведомости: те же файлы, кроме тематических планов
        StatementGenerator statementGenerator =
                new StatementGenerator(subjectRepository, teacherRepository, new SpecialtyRepository());
        app.post("/api/statements", new StatementController(statementGenerator)::generate);

        // В ZIP на все группы кладём и журналы, и ведомости
        JournalController journal = new JournalController(
                new JournalGenerator(subjectRepository, teacherRepository), planStorage, statementGenerator);
        app.post("/api/journal", journal::generate);
        app.post("/api/journals", journal::generateAll); // все группы сразу, ZIP

        // Тематические планы на сервере: список, загрузка (замена), удаление
        PlanController plans = new PlanController(planStorage);
        app.get("/api/plans", plans::getAll);
        app.post("/api/plans", plans::upload);
        app.delete("/api/plans", plans::delete);

        return app;
    }
}
