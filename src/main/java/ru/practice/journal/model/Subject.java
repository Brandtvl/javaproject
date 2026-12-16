package ru.practice.journal.model;

// Предмет. У него два названия:
// fgosName  — официальное, по ФГОС, с кодом: "ОГСЭ.05 Физическая культура"
//             (так он называется в учебном плане и в academic_performance);
// otherName — как он пишется в других файлах, например в расписании: "Физ-ра".
//             Может быть пустым.
// По этим двум названиям мы понимаем, что "Физ-ра" и "ОГСЭ.05 Физическая культура" — один предмет.
public class Subject {

    private String fgosName;
    private String otherName;

    public Subject() {
    }

    public Subject(String fgosName, String otherName) {
        this.fgosName = fgosName;
        this.otherName = otherName;
    }

    public String getFgosName() {
        return fgosName;
    }

    public void setFgosName(String fgosName) {
        this.fgosName = fgosName;
    }

    public String getOtherName() {
        return otherName;
    }

    public void setOtherName(String otherName) {
        this.otherName = otherName;
    }

    @Override
    public String toString() {
        return fgosName + " (" + otherName + ")";
    }
}
