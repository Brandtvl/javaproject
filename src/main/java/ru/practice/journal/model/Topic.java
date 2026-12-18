package ru.practice.journal.model;

// Одна тема из тематического плана предмета.
// section — раздел, в котором лежит тема (бывает не у всех предметов, тогда null),
// title   — название темы, например "Тема 1. Введение в учебную дисциплину",
// hours   — сколько часов на тему (занятие = 2 часа, значит занятий hours / 2).
public class Topic {

    private String section;
    private String title;
    private int hours;

    public Topic(String section, String title, int hours) {
        this.section = section;
        this.title = title;
        this.hours = hours;
    }

    public String getSection() {
        return section;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public int getHours() {
        return hours;
    }

    public void setHours(int hours) {
        this.hours = hours;
    }

    @Override
    public String toString() {
        return title + " | " + hours + " ч";
    }
}
