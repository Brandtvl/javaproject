package ru.practice.journal.model;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

// Один предмет из расписания ФГОС: сколько часов, кто ведёт и в какие дни занятия.
public class SubjectSchedule {

    private String subject;   // название по ФГОС, например "ОП.10 Численные методы"
    private int totalHours;   // всего часов по учебному плану
    private String teacher;   // преподаватель из расписания (там только фамилия)
    private String controlForm = ""; // форма аттестации из "Уч планы": "экз ...", "дифзачет", "контр"
    private List<LocalDate> dates = new ArrayList<>(); // даты занятий, по порядку

    public SubjectSchedule(String subject, int totalHours) {
        this.subject = subject;
        this.totalHours = totalHours;
    }

    public String getSubject() {
        return subject;
    }

    public int getTotalHours() {
        return totalHours;
    }

    public String getTeacher() {
        return teacher;
    }

    public void setTeacher(String teacher) {
        this.teacher = teacher;
    }

    public String getControlForm() {
        return controlForm;
    }

    public void setControlForm(String controlForm) {
        this.controlForm = controlForm;
    }

    // Одна дата = одно занятие. Если в день две пары, дата будет в списке два раза.
    public List<LocalDate> getDates() {
        return dates;
    }

    public void addDate(LocalDate date) {
        dates.add(date);
    }

    // Сколько занятий должно быть по плану: каждое занятие 2 часа
    public int getPlannedLessons() {
        return totalHours / 2;
    }

    @Override
    public String toString() {
        return subject + " | " + totalHours + " ч | " + teacher + " | занятий: " + dates.size();
    }
}
