package ru.practice.journal.model;

// Сведения о группе из первых строк контингента:
//   "2 семестр 25-26"
//   "Группа для журнала: 2Р1-НН-9.24 - 2 курс на базе 9 класса"
// Нужны для шапки зачётной ведомости. Если чего-то в файле нет, там 0.
public class GroupInfo {

    private final int semester;  // семестр в учебном году: 1 или 2
    private final int yearStart; // первый год учебного года: 2025 для "25-26"
    private final int course;    // курс: 2

    public GroupInfo(int semester, int yearStart, int course) {
        this.semester = semester;
        this.yearStart = yearStart;
        this.course = course;
    }

    public int getSemester() {
        return semester;
    }

    public int getCourse() {
        return course;
    }

    // "2025-2026"
    public String getAcademicYear() {
        if (yearStart == 0) {
            return "____-____";
        }
        return yearStart + "-" + (yearStart + 1);
    }

    // Семестр с начала учёбы: 2 курс, 2 семестр -> 4 (как в сводной ведомости образца)
    public int getSemesterFromStart() {
        if (course == 0 || semester == 0) {
            return 0;
        }
        return (course - 1) * 2 + semester;
    }
}
