package ru.practice.journal.repository;

import ru.practice.journal.model.Topic;
import ru.practice.journal.parser.PdfPlanParser;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Тематические планы из PDF ("Комплект РП ... 2026-27.pdf"), которые загрузила Валентина.
//
// Файлов может быть сколько угодно (на каждый курс свои), в каком из них лежит предмет,
// заранее неизвестно. Поэтому читаем все и ищем предмет по названию.
// У одного предмета бывает несколько семестров — берём тот,
// где часов ближе всего к часам из расписания ФГОС.
public class PlanRepository {

    // название предмета из PDF -> семестры -> темы
    private final Map<String, List<List<Topic>>> plans = new LinkedHashMap<>();

    public PlanRepository(Map<String, List<List<Topic>>> plans) {
        this.plans.putAll(plans);
    }

    // Пустой список планов (PDF не загрузили)
    public static PlanRepository empty() {
        return new PlanRepository(new LinkedHashMap<>());
    }

    // Читает все загруженные PDF и складывает их планы вместе
    public static PlanRepository fromPdfs(List<InputStream> files) throws IOException {
        Map<String, List<List<Topic>>> all = new LinkedHashMap<>();
        for (InputStream in : files) {
            all.putAll(new PdfPlanParser().parse(in));
        }
        return new PlanRepository(all);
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
