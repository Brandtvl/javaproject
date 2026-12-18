package ru.practice.journal.model;

// Специальность и квалификация группы, например
// "09.02.07 Информационные системы и программирование" и "разработчик веб и мультимедийных приложений".
// letter — буква направления в номере группы: "2Р1-НН-9.24" -> "Р".
public class Specialty {

    private final String letter;
    private final String name;
    private final String qualification;

    public Specialty(String letter, String name, String qualification) {
        this.letter = letter;
        this.name = name;
        this.qualification = qualification;
    }

    public String getLetter() {
        return letter;
    }

    public String getName() {
        return name;
    }

    public String getQualification() {
        return qualification;
    }
}
