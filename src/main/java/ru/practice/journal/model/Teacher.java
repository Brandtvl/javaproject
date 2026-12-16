package ru.practice.journal.model;

// Преподаватель: ФИО с инициалами и предмет, который он ведёт.
// Пустой конструктор и сеттеры нужны библиотеке Jackson,
// чтобы она могла собрать объект из JSON, который присылает сайт.
public class Teacher {

    private String fio;     // например "Калинина В.Н."
    private String subject; // название предмета по ФГОС, например "ОП.10 Численные методы"

    public Teacher() {
    }

    public Teacher(String fio, String subject) {
        this.fio = fio;
        this.subject = subject;
    }

    public String getFio() {
        return fio;
    }

    public void setFio(String fio) {
        this.fio = fio;
    }

    public String getSubject() {
        return subject;
    }

    public void setSubject(String subject) {
        this.subject = subject;
    }

    @Override
    public String toString() {
        return fio + " — " + subject;
    }
}
