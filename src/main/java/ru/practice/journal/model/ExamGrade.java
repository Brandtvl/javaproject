package ru.practice.journal.model;

// Оценка студента за экзамен по одному предмету (из выгрузки LXP).
public class ExamGrade {

    private String fio;     // ФИО студента
    private String subject; // предмет по ФГОС, например "ОП.10 Численные методы"
    private int grade;      // оценка 2..5

    public ExamGrade(String fio, String subject, int grade) {
        this.fio = fio;
        this.subject = subject;
        this.grade = grade;
    }

    public String getFio() {
        return fio;
    }

    public String getSubject() {
        return subject;
    }

    public int getGrade() {
        return grade;
    }

    @Override
    public String toString() {
        return fio + " | " + subject + " | " + grade;
    }
}
