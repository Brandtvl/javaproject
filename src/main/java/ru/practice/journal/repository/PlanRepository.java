package ru.practice.journal.repository;

import ru.practice.journal.model.Topic;
import ru.practice.journal.parser.PdfPlanParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Тематические планы, которые всегда лежат в сервисе:
// 4 PDF-комплекта рабочих программ в src/main/resources/plans/.
//
// В каком из 4 файлов лежит предмет, заранее неизвестно, поэтому читаем все
// и ищем предмет по названию. У одного предмета бывает несколько семестров —
// берём тот, где часов ближе всего к часам из расписания ФГОС.
//
// Чтобы обновить планы на новый учебный год, достаточно заменить PDF в папке plans
// (имена файлов — в списке FILES).
public class PlanRepository {

    static final String[] FILES = {
            "/plans/ogse-en.pdf", // ОГСЭ и ЕН (философия, история, английский, физкультура, математика...)
            "/plans/op.pdf",      // ОП — общепрофессиональные дисциплины
            "/plans/pm.pdf",      // ПМ — профессиональные модули (в журнале это МДК)
            "/plans/up-pp.pdf"    // УП и ПП — учебные и производственные практики
    };

    // Чтение 4 PDF занимает пару секунд, поэтому делаем его один раз на весь сервис
    private static PlanRepository builtIn;

    // название предмета из PDF -> семестры -> темы
    private final Map<String, List<List<Topic>>> plans = new LinkedHashMap<>();

    public PlanRepository(Map<String, List<List<Topic>>> plans) {
        this.plans.putAll(plans);
    }

    // Планы из PDF внутри сервиса (читаются при первом обращении)
    public static synchronized PlanRepository builtIn() {
        if (builtIn == null) {
            Map<String, List<List<Topic>>> all = new LinkedHashMap<>();
            for (String file : FILES) {
                try (InputStream in = PlanRepository.class.getResourceAsStream(file)) {
                    if (in == null) {
                        throw new IllegalStateException("В сервисе нет файла " + file);
                    }
                    all.putAll(new PdfPlanParser().parse(in));
                } catch (IOException e) {
                    throw new UncheckedIOException("Не удалось прочитать " + file, e);
                }
            }
            builtIn = new PlanRepository(all);
        }
        return builtIn;
    }

    // Все названия предметов, которые нашлись в PDF
    public List<String> getSubjects() {
        return new ArrayList<>(plans.keySet());
    }

    // Все семестры предмета (точное название, как в PDF)
    public List<List<Topic>> getSemesters(String pdfName) {
        return plans.getOrDefault(pdfName, new ArrayList<>());
    }

    // Темы предмета для журнала.
    // subject — название по ФГОС ("ОП.05 История дизайна"), hours — часы из расписания ФГОС.
    // Если предмета в PDF нет — пустой список.
    public List<Topic> find(String subject, int hours) {
        String pdfName = findName(subject);
        if (pdfName == null) {
            return new ArrayList<>();
        }

        // Семестр, где сумма часов тем ближе всего к часам ФГОС
        List<Topic> best = new ArrayList<>();
        int bestDiff = Integer.MAX_VALUE;
        for (List<Topic> semester : plans.get(pdfName)) {
            int diff = Math.abs(sumHours(semester) - hours);
            if (diff < bestDiff) {
                best = semester;
                bestDiff = diff;
            }
        }
        return best;
    }

    // Название предмета в PDF по названию ФГОС. Сравниваем без кода и без регистра:
    // "ЕН.03 Информационное обеспечение профессиональной деятельности" ==
    // "ЕН.03 ИНФОРМАЦИОННОЕ ОБЕСПЕЧЕНИЕ ПРОФЕССИОНАЛЬНОЙ ДЕЯТЕЛЬНОСТИ".
    // Коды не сравниваем: в разных учебных планах у одного предмета бывают разные коды.
    String findName(String subject) {
        String wanted = simplify(subject);
        if (wanted.isEmpty()) {
            return null;
        }
        // Сначала ищем точное совпадение
        for (String name : plans.keySet()) {
            if (simplify(name).equals(wanted)) {
                return name;
            }
        }
        // Потом — когда одно название начинается с другого
        // ("Физическая культура" и "Физическая культура (ОФП)")
        for (String name : plans.keySet()) {
            String pdf = simplify(name);
            if (pdf.length() >= 8 && wanted.length() >= 8
                    && (pdf.startsWith(wanted) || wanted.startsWith(pdf))) {
                return name;
            }
        }
        return null;
    }

    // "ОГСЭ 04. Иностранный язык в проф. деятельности" -> "иностранныйязыквпрофдеятельности":
    // убираем код в начале, регистр, пробелы и знаки препинания
    static String simplify(String name) {
        String withoutCode = name.trim().replaceFirst("^[А-ЯA-Z]+[\\s.]*\\d[\\d.\\s]*", "");
        return withoutCode.toLowerCase().replace('ё', 'е').replaceAll("[^а-яa-z0-9]", "");
    }

    private static int sumHours(List<Topic> topics) {
        int sum = 0;
        for (Topic t : topics) {
            sum += t.getHours();
        }
        return sum;
    }
}
