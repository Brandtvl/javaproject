package ru.practice.journal.e2e;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.Download;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.options.FilePayload;
import io.javalin.Javalin;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import ru.practice.journal.Main;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

// E2E-тесты (end-to-end, "от начала до конца").
// Тест делает всё как Валентина: запускает сервер, открывает сайт в настоящем
// браузере Chromium, выбирает файлы, нажимает кнопки и проверяет скачанный журнал.
// Так проверяется сразу всё вместе: страница, JavaScript, API и сборка Excel.
//
// Запуск: mvn test -Pe2e  (при первом запуске Playwright сам скачает Chromium)
@Tag("e2e")
class JournalE2ETest {

    private static final String GROUP = "2Р1-НН-9.24";

    // Браузер один на все тесты (он долго запускается)
    private static Playwright playwright;
    private static Browser browser;

    // Сервер и вкладка новые в каждом тесте: справочники в памяти, тесты не мешают друг другу
    private Javalin app;
    private Page page;

    @BeforeAll
    static void startBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch(); // без окна (headless)
    }

    @AfterAll
    static void stopBrowser() {
        browser.close();
        playwright.close();
    }

    @BeforeEach
    void startServer() {
        app = Main.createApp();
        app.start(0); // 0 = любой свободный порт
        page = browser.newPage();
    }

    @AfterEach
    void stopServer() {
        page.close();
        app.stop();
    }

    // ---------- Помощники ----------

    private void open(String pageName) {
        page.navigate("http://localhost:" + app.port() + "/" + pageName);
    }

    // Путь к файлу из src/test/resources
    private static Path resource(String name) throws Exception {
        return Paths.get(JournalE2ETest.class.getResource("/" + name).toURI());
    }

    // Выбрать файл в поле <input type="file" name="...">
    private void chooseFile(String field, String resourceName) throws Exception {
        page.setInputFiles("input[name=" + field + "]", resource(resourceName));
    }

    // Выбрать "плохой" файл, которого нет на диске: имя и содержимое задаём прямо в тесте
    private void chooseBadFile(String field, String fileName, byte[] content) {
        page.setInputFiles("input[name=" + field + "]",
                new FilePayload(fileName, "application/octet-stream", content));
    }

    // Все 4 настоящих файла из папки (пустая строка = src/test/resources)
    private void chooseAllFiles(String folder) throws Exception {
        chooseFile("contingent", folder + "contingent.docx");
        chooseFile("thematicPlan", folder + "thematic_plan.docx");
        chooseFile("fgos", folder + "fgos_schedule.xlsx");
        chooseFile("academicPerformance", folder + "academic_performance.xlsx");
    }

    // Есть ли текст в какой-нибудь клетке листа
    private static boolean sheetContains(Sheet sheet, String text) {
        for (Row row : sheet) {
            for (Cell cell : row) {
                if (cell.toString().contains(text)) {
                    return true;
                }
            }
        }
        return false;
    }

    // ---------- Сценарии ----------

    // Сценарий 1. Сайт открывается, значок показывает, что сервер работает
    @Test
    void mainPageShowsServerIsWorking() {
        open("index.html");

        assertThat(page).hasTitle("Журнал группы | IT Hub");
        assertThat(page.locator("#healthStatus")).hasText("Сервер работает");
    }

    // Кнопка "Очистить" и обновление страницы сбрасывают выбранные файлы
    @Test
    void clearButtonAndReloadResetForm() throws Exception {
        open("index.html");
        chooseAllFiles("");
        assertEquals(1, page.locator("input[name=contingent]").evaluate("el => el.files.length"));

        page.click("#clearBtn");
        assertEquals(0, page.locator("input[name=contingent]").evaluate("el => el.files.length"));

        chooseAllFiles("");
        page.reload();
        assertEquals(0, page.locator("input[name=fgos]").evaluate("el => el.files.length"));
    }

    // Сценарий 2. Загрузили 4 файла, нажали "Сформировать журнал" -> скачался журнал группы
    @Test
    void journalForOneGroup() throws Exception {
        open("index.html");
        chooseAllFiles("");
        page.fill("input[name=group]", GROUP);

        // Нажимаем кнопку и ждём, пока браузер скачает файл
        Download download = page.waitForDownload(() -> page.click("#journalBtn"));

        assertEquals("Журнал " + GROUP + ".xlsx", download.suggestedFilename());
        assertThat(page.locator("#journalMessage")).hasText("Готово, файл журнала скачан.");

        // Открываем скачанный файл как книгу Excel
        try (InputStream in = Files.newInputStream(download.path());
             Workbook workbook = new XSSFWorkbook(in)) {
            assertEquals(26, workbook.getNumberOfSheets()); // 13 предметов по 2 листа
            Sheet sheet = workbook.getSheet("Ж ОГСЭ.03 Психология общения");
            assertNotNull(sheet);
            assertTrue(sheetContains(sheet, "Ветошкин"), "в журнале нет студента из контингента");
        }
    }

    // Сценарий 3. Кнопка "Журналы и ведомости на все группы (ZIP)" -> архив с журналом и ведомостями на каждую группу
    @Test
    void zipWithAllGroups() throws Exception {
        open("index.html");
        chooseAllFiles("two_groups/");

        Download download = page.waitForDownload(() -> page.click("#allJournalsBtn"));

        assertEquals("Журналы.zip", download.suggestedFilename());

        // Что лежит в архиве
        List<String> names = new ArrayList<>();
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(download.path()))) {
            for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                names.add(entry.getName());
            }
        }
        assertEquals(List.of("Журнал 2Д1-НН-9.24.xlsx", "Ведомости 2Д1-НН-9.24.xlsx",
                "Журнал 2Р1-НН-9.24.xlsx", "Ведомости 2Р1-НН-9.24.xlsx"), names);

        // Группа 2П1 есть только в успеваемости, её нет в контингенте: сайт говорит, что пропустил её
        Locator message = page.locator("#journalMessage");
        assertThat(message).containsText("Готово, архив с журналами и ведомостями скачан.");
        assertThat(message).containsText("Пропущено");
        assertThat(message).containsText("2П1-НН-9.24");
    }

    // Сценарий 4. Список групп из файла успеваемости попадает в подсказки поля "Группа"
    @Test
    void groupsFromAcademicPerformance() throws Exception {
        open("index.html");
        page.setInputFiles("#academicPerformanceGroups", resource("two_groups/academic_performance.xlsx"));
        page.click("#groupsBtn");

        assertThat(page.locator("#groupsMessage")).containsText("2Р1-НН-9.24");
        assertThat(page.locator("#groupsMessage")).containsText("2Д1-НН-9.24");
        assertThat(page.locator("#groupList option[value='2Д1-НН-9.24']")).hasCount(1);
    }

    // Сценарии 5-8. Плохие файлы: вместо журнала красное сообщение с понятной ошибкой,
    // а кнопка снова активна (можно исправить файл и попробовать ещё раз)
    private void checkJournalError(String expectedText) {
        page.click("#journalBtn");

        Locator message = page.locator("#journalMessage");
        assertThat(message).containsText(expectedText);
        assertThat(message).hasClass("message error");
        assertThat(page.locator("#journalBtn")).isEnabled();
    }

    @Test
    void errorWhenContingentIsNotDocx() throws Exception {
        open("index.html");
        chooseAllFiles("");
        chooseBadFile("contingent", "contingent.docx", "это не docx".getBytes(StandardCharsets.UTF_8));

        checkJournalError("Файл контингента не открывается");
    }

    @Test
    void errorWhenFgosFileIsEmpty() throws Exception {
        open("index.html");
        chooseAllFiles("");
        chooseBadFile("fgos", "fgos.xlsx", new byte[0]);

        checkJournalError("Файл расписания ФГОС пустой");
    }

    @Test
    void errorWhenFilesAreMixedUp() throws Exception {
        // В поле успеваемости (нужен .xlsx) по ошибке выбрали контингент (.docx)
        open("index.html");
        chooseAllFiles("");
        chooseFile("academicPerformance", "contingent.docx");

        checkJournalError("Файл успеваемости не открывается. Нужен файл Excel (.xlsx)");
    }

    @Test
    void errorWhenGroupIsUnknown() throws Exception {
        open("index.html");
        chooseAllFiles("");
        page.fill("input[name=group]", "9Х9-НЕТ");

        checkJournalError("В файле контингента нет студентов группы 9Х9-НЕТ");
    }

    // Сценарий 9. Добавить преподавателя, увидеть его в таблице, нельзя добавить второй раз, удалить
    @Test
    void addAndDeleteTeacher() {
        open("teachers.html");
        Locator row = page.locator("#teachersTableBody tr", new Page.LocatorOptions().setHasText("Тестов Т.Т."));

        page.fill("input[name=fio]", "Тестов Т.Т.");
        page.selectOption("#subjectSelect", "ОГСЭ.03 Психология общения");
        page.click("#teacherForm button[type=submit]");

        assertThat(page.locator("#teacherMessage")).hasText("Преподаватель добавлен.");
        assertThat(row).hasCount(1);

        // Второй раз того же преподавателя добавить нельзя
        page.fill("input[name=fio]", "Тестов Т.Т.");
        page.selectOption("#subjectSelect", "ОГСЭ.03 Психология общения");
        page.click("#teacherForm button[type=submit]");
        assertThat(page.locator("#teacherMessage")).hasText("Такой преподаватель уже есть");

        // Удаляем кнопкой в строке таблицы
        row.locator("button").click();
        assertThat(row).hasCount(0);
    }

    // Сценарий 10. Добавить предмет: он появляется в таблице и в списке предметов у преподавателей
    @Test
    void addAndDeleteSubject() {
        open("teachers.html");
        Locator row = page.locator("#subjectsTableBody tr", new Page.LocatorOptions().setHasText("ОП.99 Тестовый предмет"));

        page.fill("input[name=fgosName]", "ОП.99 Тестовый предмет");
        page.fill("input[name=otherName]", "Тест");
        page.click("#subjectForm button[type=submit]");

        assertThat(page.locator("#subjectMessage")).hasText("Предмет добавлен.");
        assertThat(row).hasCount(1);
        assertThat(page.locator("#subjectSelect option[value='ОП.99 Тестовый предмет']")).hasCount(1);

        row.locator("button").click();
        assertThat(row).hasCount(0);
    }

    // Сценарий 11. Предмет, у которого есть преподаватели, удалить нельзя: сайт показывает окно с ошибкой
    @Test
    void cannotDeleteSubjectWithTeachers() {
        open("teachers.html");

        // Запоминаем текст всплывающего окна (alert) и закрываем его
        List<String> alerts = new ArrayList<>();
        page.onDialog(dialog -> {
            alerts.add(dialog.message());
            dialog.accept();
        });

        page.locator("#subjectsTableBody tr", new Page.LocatorOptions().setHasText("ОГСЭ.03 Психология общения"))
                .locator("button").click();

        page.waitForCondition(() -> !alerts.isEmpty());
        assertEquals("Сначала удалите преподавателей этого предмета", alerts.get(0));
        // Предмет остался в таблице
        assertThat(page.locator("#subjectsTableBody tr", new Page.LocatorOptions().setHasText("ОГСЭ.03 Психология общения")))
                .hasCount(1);
    }

    // Сценарий 12. Полный путь: заменили преподавателя на сайте -> новое ФИО попало в журнал
    @Test
    void newTeacherGetsIntoJournal() throws Exception {
        String subject = "ОГСЭ.03 Психология общения";

        // 1) На странице преподавателей удаляем старого преподавателя предмета и добавляем нового
        open("teachers.html");
        Locator oldRow = page.locator("#teachersTableBody tr", new Page.LocatorOptions().setHasText(subject));
        assertThat(oldRow).hasCount(1);
        oldRow.locator("button").click();
        assertThat(oldRow).hasCount(0);

        page.fill("input[name=fio]", "Новиков Н.Н.");
        page.selectOption("#subjectSelect", subject);
        page.click("#teacherForm button[type=submit]");
        assertThat(page.locator("#teacherMessage")).hasText("Преподаватель добавлен.");

        // 2) Переходим на главную по ссылке в меню и собираем журнал
        page.click("nav >> text=Журнал");
        chooseAllFiles("");
        Download download = page.waitForDownload(() -> page.click("#journalBtn"));

        // 3) В журнале по этому предмету стоит новый преподаватель
        try (InputStream in = Files.newInputStream(download.path());
             Workbook workbook = new XSSFWorkbook(in)) {
            Sheet sheet = workbook.getSheet("Ж " + subject);
            assertTrue(sheetContains(sheet, "Новиков Н.Н."), "в журнале нет нового преподавателя");
        }
    }
}
