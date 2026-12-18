package ru.practice.journal.repository;

import ru.practice.journal.model.Specialty;

import java.util.ArrayList;
import java.util.List;

// "База данных" специальностей: обычный список в памяти.
// В исходных файлах (контингент, расписание, LXP) специальности нет,
// поэтому узнаём её по букве в номере группы: 2Р1-НН-9.24 -> Р, 2Д1-НН-9.24 -> Д.
public class SpecialtyRepository {

    private final List<Specialty> specialties = new ArrayList<>();

    public SpecialtyRepository() {
        // Из образца ведомостей 2Р1-НН-9.24
        specialties.add(new Specialty("Р", "09.02.07 Информационные системы и программирование",
                "разработчик веб и мультимедийных приложений"));
        // Из рабочих программ 54.02.01 Дизайн (PDF-планы группы 2Д1-НН-9.24)
        specialties.add(new Specialty("Д", "54.02.01 Дизайн (по отраслям)", "дизайнер"));
    }

    public List<Specialty> findAll() {
        return specialties;
    }

    // Специальность группы или null, если буквы нет в списке
    public Specialty findByGroup(String group) {
        String letter = letterOf(group);
        for (Specialty s : specialties) {
            if (s.getLetter().equalsIgnoreCase(letter)) {
                return s;
            }
        }
        return null;
    }

    // Буквы после первых цифр: "2Р1-НН-9.24" -> "Р", "2ВР/24-9" -> "ВР"
    static String letterOf(String group) {
        String result = "";
        for (char c : group.trim().toCharArray()) {
            if (Character.isLetter(c)) {
                result += c;
            } else if (!result.isEmpty()) {
                break; // буквы кончились
            }
        }
        return result;
    }
}
