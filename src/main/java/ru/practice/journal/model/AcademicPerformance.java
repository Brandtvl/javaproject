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
    public Integer getExamGrade(String fio, String subject) {
        int sum = 0;
        int count = 0;
        for (ExamGrade g : grades) {
            if (g.getFio().equals(fio) && g.getSubject().equals(subject)) {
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
