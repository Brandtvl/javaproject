package ru.practice.journal.model;

import java.util.List;

// Что мы достали из academic_performance для одной группы:
// номер группы, список предметов (вкладки журнала) и оценки за экзамен.
public class AcademicPerformance {

    private String group;
    private List<String> subjects;
    private List<ExamGrade> grades;

    public AcademicPerformance(String group, List<String> subjects, List<ExamGrade> grades) {
        this.group = group;
        this.subjects = subjects;
        this.grades = grades;
    }

    public String getGroup() {
        return group;
    }

    public List<String> getSubjects() {
        return subjects;
    }

    public List<ExamGrade> getGrades() {
        return grades;
    }

    // Итоговая оценка студента по предмету.
    // Бывает, что на один предмет ФГОС приходится два курса LXP
    // (например, "JavaScript DOM" и "Node.js" -> МДК.05.01),
    // тогда берём среднее и округляем: 4 и 3 -> 3.5 -> 4.
    // Если оценок нет, возвращаем null.
    //
    // Предмет совпадает, если название то же самое ("ОП.10 Численные методы")
    // или в выгрузке оно без кода ("Физическая культура" для "ОГСЭ.05 Физическая культура").
    public Integer getExamGrade(String fio, String subject) {
        int sum = 0;
        int count = 0;
        for (ExamGrade g : grades) {
            boolean sameSubject = g.getSubject().equals(subject) || subject.endsWith(" " + g.getSubject());
            if (g.getFio().equals(fio) && sameSubject) {
                sum += g.getGrade();
                count++;
            }
        }
        if (count == 0) {
            return null;
        }
        return (int) Math.round((double) sum / count);
    }
}
